import json
import math
import shutil
import time
from pathlib import Path
import numpy as np
import torch
import torch.nn as nn
import torch.nn.functional as F
import coremltools as ct
import coremltools.optimize as cto

WORK = Path("/tmp/indicxlit-work")
OUT = Path("/Users/Apple/Development/vipi-invitations-ios-20261129/data/scriptcore")
PAD_IDX, EOS_IDX, UNK_IDX = 1, 2, 3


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
    emb[padding_idx, :] = 0.0
    return emb


class BatchFirstMHA(nn.Module):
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

    def forward(self, query, key, value, attn_mask=None):
        # query: (B, T, 256), key/value: (B, S, 256)
        q = self.q_proj(query) * self.scaling
        k = self.k_proj(key)
        v = self.v_proj(value)
        # Reshape without multiplying dynamic dims: (B, T, 4, 64) -> (B, 4, T, 64)
        q = q.reshape(q.shape[0], q.shape[1], self.num_heads, self.head_dim).transpose(
            1, 2
        )
        k = k.reshape(k.shape[0], k.shape[1], self.num_heads, self.head_dim).transpose(
            1, 2
        )
        v = v.reshape(v.shape[0], v.shape[1], self.num_heads, self.head_dim).transpose(
            1, 2
        )
        attn_weights = torch.matmul(q, k.transpose(-2, -1))  # (B, 4, T, S)
        if attn_mask is not None:
            attn_weights = attn_weights + attn_mask
        attn_probs = F.softmax(attn_weights, dim=-1)
        attn = torch.matmul(attn_probs, v)  # (B, 4, T, 64)
        attn = attn.transpose(1, 2).contiguous()
        attn = attn.reshape(attn.shape[0], attn.shape[1], self.embed_dim)
        return self.out_proj(attn)


class FairseqEncoderLayer(nn.Module):
    def __init__(self, d=256, h=4, ffn=1024):
        super().__init__()
        self.self_attn = BatchFirstMHA(d, h)
        self.self_attn_layer_norm = nn.LayerNorm(d)
        self.fc1 = nn.Linear(d, ffn)
        self.fc2 = nn.Linear(ffn, d)
        self.final_layer_norm = nn.LayerNorm(d)

    def forward(self, x):
        xn = self.self_attn_layer_norm(x)
        x = x + self.self_attn(xn, xn, xn)
        x = x + self.fc2(F.gelu(self.fc1(self.final_layer_norm(x))))
        return x


class FairseqDecoderLayer(nn.Module):
    def __init__(self, d=256, h=4, ffn=1024):
        super().__init__()
        self.self_attn = BatchFirstMHA(d, h)
        self.self_attn_layer_norm = nn.LayerNorm(d)
        self.encoder_attn = BatchFirstMHA(d, h)
        self.encoder_attn_layer_norm = nn.LayerNorm(d)
        self.fc1 = nn.Linear(d, ffn)
        self.fc2 = nn.Linear(ffn, d)
        self.final_layer_norm = nn.LayerNorm(d)

    def forward(self, x, encoder_out, self_attn_mask):
        xn = self.self_attn_layer_norm(x)
        x = x + self.self_attn(xn, xn, xn, attn_mask=self_attn_mask)
        x = x + self.encoder_attn(
            self.encoder_attn_layer_norm(x), encoder_out, encoder_out
        )
        x = x + self.fc2(F.gelu(self.fc1(self.final_layer_norm(x))))
        return x


class CoreMLFairseqEncoder(nn.Module):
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
        # src_tokens: (1, S) int32
        S = src_tokens.shape[1]
        pos = self.pos_table[2 : 2 + S].unsqueeze(0)
        x = self.embed_scale * self.embed_tokens(src_tokens.to(torch.long)) + pos
        x = self.layernorm_embedding(x)
        for layer in self.layers:
            x = layer(x)
        return self.layer_norm(x)  # (1, S, 256)


class CoreMLFairseqDecoder(nn.Module):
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
        tri = torch.triu(torch.ones((64, 64), dtype=torch.float32), diagonal=1) * -1e4
        self.register_buffer("causal_buf", tri)

    def forward(self, prev_output_tokens, encoder_out):
        # prev_output_tokens: (B, T) int32, encoder_out: (B, S, 256)
        T = prev_output_tokens.shape[1]
        pos = self.pos_table[2 : 2 + T].unsqueeze(0)
        x = (
            self.embed_scale * self.embed_tokens(prev_output_tokens.to(torch.long))
            + pos
        )
        x = self.layernorm_embedding(x)
        causal_mask = self.causal_buf[:T, :T].unsqueeze(0).unsqueeze(0)
        for layer in self.layers:
            x = layer(x, encoder_out, causal_mask)
        x = self.layer_norm(x)
        last = x[:, T - 1, :]  # (B, 256)
        return self.output_projection(last)  # (B, 806)


ckpt = torch.load(
    WORK / "transformer/indicxlit.pt", map_location="cpu", weights_only=False
)["model"]
enc = CoreMLFairseqEncoder()
dec = CoreMLFairseqDecoder()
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
assert enc.load_state_dict(enc_sd, strict=False).missing_keys == ["pos_table"]
assert sorted(dec.load_state_dict(dec_sd, strict=False).missing_keys) == [
    "causal_buf",
    "pos_table",
]
enc.eval()
dec.eval()

with torch.no_grad():
    sample_src = torch.tensor([[38, 4, 4, 19, 2]], dtype=torch.int32)
    sample_eo = enc(sample_src)
    sample_prev = torch.tensor([[2, 18, 5], [2, 18, 6]], dtype=torch.int32)
    sample_eo_b = sample_eo.repeat(2, 1, 1)
    traced_enc = torch.jit.trace(enc, (sample_src,))
    traced_dec = torch.jit.trace(dec, (sample_prev, sample_eo_b))

print("Converting encoder to CoreML MLProgram...")
ml_enc = ct.convert(
    traced_enc,
    convert_to="mlprogram",
    minimum_deployment_target=ct.target.iOS18,
    inputs=[
        ct.TensorType(
            name="src_tokens", shape=(1, ct.RangeDim(2, 40, default=8)), dtype=np.int32
        )
    ],
    outputs=[ct.TensorType(name="encoder_out", dtype=np.float32)],
)
print("Converting decoder to CoreML MLProgram...")
ml_dec = ct.convert(
    traced_dec,
    convert_to="mlprogram",
    minimum_deployment_target=ct.target.iOS18,
    inputs=[
        ct.TensorType(
            name="prev_output_tokens",
            shape=(ct.RangeDim(1, 8, default=6), ct.RangeDim(1, 36, default=4)),
            dtype=np.int32,
        ),
        ct.TensorType(
            name="encoder_out",
            shape=(ct.RangeDim(1, 8, default=6), ct.RangeDim(2, 40, default=8), 256),
            dtype=np.float32,
        ),
    ],
    outputs=[ct.TensorType(name="logits", dtype=np.float32)],
)

op_cfg = cto.coreml.OpLinearQuantizerConfig(
    mode="linear_symmetric", dtype="int8", weight_threshold=512
)
cfg = cto.coreml.OptimizationConfig(global_config=op_cfg)
ml_enc_q = cto.coreml.linear_quantize_weights(ml_enc, config=cfg)
ml_dec_q = cto.coreml.linear_quantize_weights(ml_dec, config=cfg)

enc_pkg = OUT / "IndicXlitEncoder.mlpackage"
dec_pkg = OUT / "IndicXlitDecoder.mlpackage"
for p in (enc_pkg, dec_pkg):
    if p.exists():
        shutil.rmtree(p)
ml_enc_q.save(str(enc_pkg))
ml_dec_q.save(str(dec_pkg))

vocab = json.loads((OUT / "indicxlit-vocab.json").read_text())
src_t2i = {s: i for i, s in enumerate(vocab["src_syms"])}
tgt_syms = vocab["tgt_syms"]
lang_ids = vocab["lang_token_ids"]


def beam_coreml(word, lang="hi", beam_size=6):
    ids = (
        [lang_ids[lang]]
        + [src_t2i[c] for c in word.lower() if c in src_t2i]
        + [EOS_IDX]
    )
    eo = ml_enc_q.predict({"src_tokens": np.array([ids], dtype=np.int32)})[
        "encoder_out"
    ]  # (1, S, 256)
    beams = [([EOS_IDX], 0.0)]
    done = []
    for _ in range(min(32, len(word) * 2 + 6)):
        if not beams:
            break
        B = len(beams)
        prev = np.array([b[0] for b in beams], dtype=np.int32)
        logits = ml_dec_q.predict(
            {"prev_output_tokens": prev, "encoder_out": np.repeat(eo, B, axis=0)}
        )["logits"]
        m = logits.max(axis=-1, keepdims=True)
        lp = (logits - m) - np.log(np.exp(logits - m).sum(axis=-1, keepdims=True))
        nxt = []
        for i, (seq, sc) in enumerate(beams):
            for tok in np.argpartition(lp[i], -beam_size)[-beam_size:]:
                ns = sc + float(lp[i, tok])
                if int(tok) == EOS_IDX:
                    t = "".join(tgt_syms[k] for k in seq[1:] if k not in (0, 1, 2, 3))
                    if t:
                        done.append((t, ns / max(1, len(seq) - 1)))
                else:
                    nxt.append((seq + [int(tok)], ns))
        nxt.sort(key=lambda x: x[1], reverse=True)
        beams = nxt[:beam_size]
        if len(done) >= beam_size * 2:
            break
    best = {}
    for t, s in done:
        if t not in best or s > best[t]:
            best[t] = s
    return sorted(best.items(), key=lambda x: x[1], reverse=True)


t0 = time.perf_counter()
for lang, w in [
    ("hi", "aap"),
    ("hi", "kal"),
    ("hi", "aana"),
    ("hi", "bharosa"),
    ("hi", "karta"),
    ("hi", "office"),
    ("ur", "salam"),
    ("gu", "namaste"),
    ("bn", "namaskar"),
]:
    res = beam_coreml(w, lang)
    print(f"  CoreML [{lang}] {w:10s} -> {[x[0] for x in res[:3]]}")
print(f"CoreML elapsed: {(time.perf_counter() - t0) * 1000:.1f} ms")
