import json, math, os, time, hashlib
import numpy as np
import torch
import torch.nn as nn
import torch.nn.functional as F

WORK = "/tmp/indicxlit-work"
LANG_LIST = [
    "en",
    "as",
    "bn",
    "brx",
    "gom",
    "gu",
    "hi",
    "kn",
    "ks",
    "mai",
    "ml",
    "mni",
    "mr",
    "ne",
    "or",
    "pa",
    "sa",
    "sd",
    "si",
    "ta",
    "te",
    "ur",
]


def load_dict(path):
    syms = ["<s>", "<pad>", "</s>", "<unk>"]
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            syms.append(line.split()[0])
    # Fairseq multilingual adds __lang__ tokens for each lang in lang_list
    for lang in LANG_LIST:
        syms.append(f"__{lang}__")
    return syms


src_syms = load_dict(f"{WORK}/corpus-bin/dict.en.txt")
tgt_syms = load_dict(f"{WORK}/corpus-bin/dict.hi.txt")
print(f"Vocab sizes: src={len(src_syms)}, tgt={len(tgt_syms)}")
assert len(src_syms) == 54, len(src_syms)
assert len(tgt_syms) == 806, len(tgt_syms)

PAD_IDX = 1
EOS_IDX = 2
UNK_IDX = 3


def make_sinusoidal_table(
    num_embeddings: int, embedding_dim: int, padding_idx: int = 1
):
    half_dim = embedding_dim // 2
    emb = math.log(10000) / (half_dim - 1)
    emb = torch.exp(torch.arange(half_dim, dtype=torch.float) * -emb)
    emb = torch.arange(num_embeddings, dtype=torch.float).unsqueeze(1) * emb.unsqueeze(
        0
    )
    emb = torch.cat([torch.sin(emb), torch.cos(emb)], dim=1).view(num_embeddings, -1)
    if embedding_dim % 2 == 1:
        emb = torch.cat([emb, torch.zeros(num_embeddings, 1)], dim=1)
    emb[padding_idx, :] = 0.0
    return emb


class FairseqMHA(nn.Module):
    def __init__(self, embed_dim=256, num_heads=4):
        super().__init__()
        self.embed_dim = embed_dim
        self.num_heads = num_heads
        self.head_dim = embed_dim // num_heads
        self.scaling = self.head_dim**-0.5
        self.q_proj = nn.Linear(embed_dim, embed_dim)
        self.k_proj = nn.Linear(embed_dim, embed_dim)
        self.v_proj = nn.Linear(embed_dim, embed_dim)
        self.out_proj = nn.Linear(embed_dim, embed_dim)

    def forward(self, query, key, value, key_padding_mask=None, attn_mask=None):
        # query: (T, B, C), key/value: (S, B, C)
        tgt_len, bsz, embed_dim = query.shape
        src_len = key.shape[0]
        q = self.q_proj(query) * self.scaling
        k = self.k_proj(key)
        v = self.v_proj(value)
        q = q.reshape(tgt_len, bsz * self.num_heads, self.head_dim).transpose(0, 1)
        k = k.reshape(src_len, bsz * self.num_heads, self.head_dim).transpose(0, 1)
        v = v.reshape(src_len, bsz * self.num_heads, self.head_dim).transpose(0, 1)
        attn_weights = torch.bmm(q, k.transpose(1, 2))  # (B*H, T, S)
        if attn_mask is not None:
            attn_weights = attn_weights + attn_mask.unsqueeze(0)
        if key_padding_mask is not None:
            attn_weights = attn_weights.view(bsz, self.num_heads, tgt_len, src_len)
            attn_weights = attn_weights.masked_fill(
                key_padding_mask.unsqueeze(1).unsqueeze(2), -1e9
            )
            attn_weights = attn_weights.view(bsz * self.num_heads, tgt_len, src_len)
        attn_probs = F.softmax(attn_weights, dim=-1)
        attn = torch.bmm(attn_probs, v)  # (B*H, T, D)
        attn = attn.transpose(0, 1).contiguous().view(tgt_len, bsz, embed_dim)
        return self.out_proj(attn)


class FairseqEncoderLayer(nn.Module):
    def __init__(self, d=256, h=4, ffn=1024):
        super().__init__()
        self.self_attn = FairseqMHA(d, h)
        self.self_attn_layer_norm = nn.LayerNorm(d)
        self.fc1 = nn.Linear(d, ffn)
        self.fc2 = nn.Linear(ffn, d)
        self.final_layer_norm = nn.LayerNorm(d)

    def forward(self, x, padding_mask):
        residual = x
        x = self.self_attn_layer_norm(x)
        x = self.self_attn(x, x, x, key_padding_mask=padding_mask)
        x = residual + x
        residual = x
        x = self.final_layer_norm(x)
        x = F.gelu(self.fc1(x))
        x = self.fc2(x)
        return residual + x


class FairseqDecoderLayer(nn.Module):
    def __init__(self, d=256, h=4, ffn=1024):
        super().__init__()
        self.self_attn = FairseqMHA(d, h)
        self.self_attn_layer_norm = nn.LayerNorm(d)
        self.encoder_attn = FairseqMHA(d, h)
        self.encoder_attn_layer_norm = nn.LayerNorm(d)
        self.fc1 = nn.Linear(d, ffn)
        self.fc2 = nn.Linear(ffn, d)
        self.final_layer_norm = nn.LayerNorm(d)

    def forward(self, x, encoder_out, encoder_padding_mask, self_attn_mask):
        residual = x
        x = self.self_attn_layer_norm(x)
        x = self.self_attn(x, x, x, attn_mask=self_attn_mask)
        x = residual + x
        residual = x
        x = self.encoder_attn_layer_norm(x)
        x = self.encoder_attn(
            x, encoder_out, encoder_out, key_padding_mask=encoder_padding_mask
        )
        x = residual + x
        residual = x
        x = self.final_layer_norm(x)
        x = F.gelu(self.fc1(x))
        x = self.fc2(x)
        return residual + x


class FairseqEncoder(nn.Module):
    def __init__(self, vocab_size=54, d=256, layers=6, h=4, ffn=1024, max_pos=128):
        super().__init__()
        self.embed_scale = math.sqrt(d)
        self.embed_tokens = nn.Embedding(vocab_size, d, padding_idx=PAD_IDX)
        self.register_buffer(
            "pos_table", make_sinusoidal_table(max_pos + PAD_IDX + 2, d, PAD_IDX)
        )
        self.layernorm_embedding = nn.LayerNorm(d)
        self.layers = nn.ModuleList(
            [FairseqEncoderLayer(d, h, ffn) for _ in range(layers)]
        )
        self.layer_norm = nn.LayerNorm(d)

    def forward(self, src_tokens):
        # src_tokens: (B, S)
        padding_mask = src_tokens.eq(PAD_IDX)
        not_pad = (~padding_mask).to(torch.int64)
        positions = torch.cumsum(not_pad, dim=1) * not_pad + PAD_IDX
        x = self.embed_scale * self.embed_tokens(src_tokens) + F.embedding(
            positions, self.pos_table
        )
        x = self.layernorm_embedding(x)
        x = x.transpose(0, 1)  # (S, B, D)
        for layer in self.layers:
            x = layer(x, padding_mask)
        x = self.layer_norm(x)
        return x, padding_mask


class FairseqDecoder(nn.Module):
    def __init__(self, vocab_size=806, d=256, layers=6, h=4, ffn=1024, max_pos=128):
        super().__init__()
        self.embed_scale = math.sqrt(d)
        self.embed_tokens = nn.Embedding(vocab_size, d, padding_idx=PAD_IDX)
        self.register_buffer(
            "pos_table", make_sinusoidal_table(max_pos + PAD_IDX + 2, d, PAD_IDX)
        )
        self.layernorm_embedding = nn.LayerNorm(d)
        self.layers = nn.ModuleList(
            [FairseqDecoderLayer(d, h, ffn) for _ in range(layers)]
        )
        self.layer_norm = nn.LayerNorm(d)
        self.output_projection = nn.Linear(d, vocab_size, bias=False)

    def forward(self, prev_output_tokens, encoder_out, encoder_padding_mask):
        # prev_output_tokens: (B, T)
        padding_mask = prev_output_tokens.eq(PAD_IDX)
        not_pad = (~padding_mask).to(torch.int64)
        positions = torch.cumsum(not_pad, dim=1) * not_pad + PAD_IDX
        x = self.embed_scale * self.embed_tokens(prev_output_tokens) + F.embedding(
            positions, self.pos_table
        )
        x = self.layernorm_embedding(x)
        x = x.transpose(0, 1)  # (T, B, D)
        T = x.shape[0]
        tri = torch.triu(
            torch.ones((T, T), dtype=torch.bool, device=x.device), diagonal=1
        )
        causal_mask = torch.zeros((T, T), dtype=x.dtype, device=x.device).masked_fill(
            tri, -1e9
        )
        for layer in self.layers:
            x = layer(x, encoder_out, encoder_padding_mask, causal_mask)
        x = self.layer_norm(x)
        last = x[-1, :, :]  # (B, D) -> logits at last position only!
        return self.output_projection(last)  # (B, V)


ckpt = torch.load(
    f"{WORK}/transformer/indicxlit.pt", map_location="cpu", weights_only=False
)["model"]
enc = FairseqEncoder()
dec = FairseqDecoder()

enc_sd = {
    k[len("encoder.") :]: v
    for k, v in ckpt.items()
    if k.startswith("encoder.") and "version" not in k and "embed_positions" not in k
}
dec_sd = {
    k[len("decoder.") :]: v
    for k, v in ckpt.items()
    if k.startswith("decoder.") and "version" not in k and "embed_positions" not in k
}

missing_e, unexp_e = enc.load_state_dict(enc_sd, strict=False)
missing_d, unexp_d = dec.load_state_dict(dec_sd, strict=False)
print("Encoder load:", missing_e, unexp_e)
print("Decoder load:", missing_d, unexp_d)
assert missing_e == ["pos_table"] and not unexp_e
assert missing_d == ["pos_table"] and not unexp_d
enc.eval()
dec.eval()

src_map = {s: i for i, s in enumerate(src_syms)}


def beam_decode(
    enc_fn, dec_fn, word: str, lang: str = "hi", beam_width: int = 4, max_len: int = 48
):
    toks = (
        [src_map[f"__{lang}__"]]
        + [src_map.get(c, UNK_IDX) for c in word.lower()]
        + [EOS_IDX]
    )
    src = np.array([toks], dtype=np.int64)
    enc_out, pad_mask = enc_fn(src)
    # Fairseq beams start with EOS_IDX (2)
    beams = [([EOS_IDX], 0.0)]
    finished = []
    for _ in range(max_len):
        cand_beams = []
        active = [b for b in beams]
        if not active:
            break
        batch_prev = np.array([b[0] for b in active], dtype=np.int64)
        enc_rep = np.repeat(enc_out, len(active), axis=1)
        mask_rep = np.repeat(pad_mask, len(active), axis=0)
        logits = dec_fn(batch_prev, enc_rep, mask_rep)
        # Mask pad/bos/unk
        logits[:, 0] = -1e9
        logits[:, 1] = -1e9
        logits[:, 3] = -1e9
        log_probs = (
            logits
            - np.log(
                np.sum(
                    np.exp(logits - logits.max(axis=-1, keepdims=True)),
                    axis=-1,
                    keepdims=True,
                )
            )
            - logits.max(axis=-1, keepdims=True)
        )
        for bi, (seq, score) in enumerate(active):
            top_ids = np.argpartition(-log_probs[bi], beam_width)[:beam_width]
            for tid in top_ids:
                tid = int(tid)
                ns = score + float(log_probs[bi, tid])
                if tid == EOS_IDX:
                    finished.append((seq[1:], ns))
                else:
                    cand_beams.append((seq + [tid], ns))
        cand_beams.sort(key=lambda x: x[1], reverse=True)
        beams = cand_beams[:beam_width]
        if len(finished) >= beam_width and (not beams or finished[0][1] >= beams[0][1]):
            break
    if not finished:
        finished = [(seq[1:], sc) for seq, sc in beams]
    finished.sort(key=lambda x: x[1], reverse=True)
    out = []
    for seq, sc in finished[:beam_width]:
        text = "".join(
            tgt_syms[i]
            for i in seq
            if i < len(tgt_syms) and not tgt_syms[i].startswith("__")
        )
        out.append((text, sc))
    return out


@torch.no_grad()
def pt_enc(src_np):
    eo, pm = enc(torch.from_numpy(src_np))
    return eo.numpy(), pm.numpy()


@torch.no_grad()
def pt_dec(prev_np, eo_np, pm_np):
    return dec(
        torch.from_numpy(prev_np), torch.from_numpy(eo_np), torch.from_numpy(pm_np)
    ).numpy()


test_cases = [
    ("hi", "aap"),
    ("hi", "kal"),
    ("hi", "aana"),
    ("hi", "main"),
    ("hi", "bharosa"),
    ("hi", "karta"),
    ("hi", "hoon"),
    ("hi", "office"),
    ("hi", "meeting"),
    ("hi", "cancel"),
    ("hi", "gayi"),
    ("hi", "namaste"),
    ("hi", "dhanyavaad"),
    ("hi", "bhai"),
    ("hi", "kya"),
    ("hi", "haal"),
    ("hi", "hai"),
    ("hi", "milte"),
    ("hi", "hain"),
    ("hi", "bharat"),
    ("bn", "namaskar"),
    ("bn", "bhalo"),
    ("ta", "vanakkam"),
    ("te", "namaskaram"),
    ("mr", "namaskar"),
    ("gu", "namaste"),
    ("kn", "namaskara"),
    ("ur", "salam"),
]
print("\n=== PyTorch FP32 Verification ===")
pt_results = {}
for lang, w in test_cases:
    res = beam_decode(pt_enc, pt_dec, w, lang=lang)
    pt_results[(lang, w)] = res
    margin = math.exp(res[0][1] - res[1][1]) if len(res) > 1 else 999.0
    print(
        f"  [{lang}] {w:12s} -> {res[0][0]:14s} (top2: {res[1][0] if len(res) > 1 else ''}, ratio={margin:.1f}x)"
    )

# Export FP32 ONNX (opset 17, legacy TorchScript exporter for maximum ORT mobile compatibility)
print("\n=== Exporting ONNX ===")
dummy_src = torch.tensor([[38, 4, 4, 18, 2]], dtype=torch.int64)
eo_d, pm_d = enc(dummy_src)
dummy_prev = torch.tensor([[2, 10, 11]], dtype=torch.int64)

torch.onnx.export(
    enc,
    (dummy_src,),
    f"{WORK}/indicxlit-encoder.fp32.onnx",
    input_names=["src_tokens"],
    output_names=["encoder_out", "encoder_padding_mask"],
    dynamic_axes={
        "src_tokens": {0: "batch", 1: "src_len"},
        "encoder_out": {0: "src_len", 1: "batch"},
        "encoder_padding_mask": {0: "batch", 1: "src_len"},
    },
    opset_version=17,
    dynamo=False,
)
torch.onnx.export(
    dec,
    (dummy_prev, eo_d, pm_d),
    f"{WORK}/indicxlit-decoder.fp32.onnx",
    input_names=["prev_output_tokens", "encoder_out", "encoder_padding_mask"],
    output_names=["logits"],
    dynamic_axes={
        "prev_output_tokens": {0: "batch", 1: "tgt_len"},
        "encoder_out": {0: "src_len", 1: "batch"},
        "encoder_padding_mask": {0: "batch", 1: "src_len"},
        "logits": {0: "batch"},
    },
    opset_version=17,
    dynamo=False,
)

from onnxruntime.quantization import quantize_dynamic, QuantType

quantize_dynamic(
    f"{WORK}/indicxlit-encoder.fp32.onnx",
    f"{WORK}/indicxlit-encoder.int8.onnx",
    weight_type=QuantType.QUInt8,
)
quantize_dynamic(
    f"{WORK}/indicxlit-decoder.fp32.onnx",
    f"{WORK}/indicxlit-decoder.int8.onnx",
    weight_type=QuantType.QUInt8,
)

for fn in [
    "indicxlit-encoder.fp32.onnx",
    "indicxlit-decoder.fp32.onnx",
    "indicxlit-encoder.int8.onnx",
    "indicxlit-decoder.int8.onnx",
]:
    sz = os.path.getsize(f"{WORK}/{fn}")
    print(f"  {fn}: {sz / 1e6:.2f} MB")

import onnxruntime as ort

sess_e = ort.InferenceSession(
    f"{WORK}/indicxlit-encoder.int8.onnx", providers=["CPUExecutionProvider"]
)
sess_d = ort.InferenceSession(
    f"{WORK}/indicxlit-decoder.int8.onnx", providers=["CPUExecutionProvider"]
)


def ort_enc(src_np):
    eo, pm = sess_e.run(None, {"src_tokens": src_np})
    return eo, pm


def ort_dec(prev_np, eo_np, pm_np):
    return sess_d.run(
        None,
        {
            "prev_output_tokens": prev_np,
            "encoder_out": eo_np,
            "encoder_padding_mask": pm_np,
        },
    )[0]


print("\n=== ONNX INT8 Verification vs PyTorch FP32 ===")
t0 = time.perf_counter()
matches = 0
for lang, w in test_cases:
    res = beam_decode(ort_enc, ort_dec, w, lang=lang)
    pt_top = pt_results[(lang, w)][0][0]
    ok = res[0][0] == pt_top
    if ok:
        matches += 1
    if not ok:
        print(f"  DIFF [{lang}] {w}: ORT={res[0][0]} vs PT={pt_top}")
elapsed = (time.perf_counter() - t0) * 1000
print(
    f"Exact top-1 match: {matches}/{len(test_cases)} | Total time for {len(test_cases)} words (beam=4): {elapsed:.1f} ms ({elapsed / len(test_cases):.1f} ms/word)"
)
