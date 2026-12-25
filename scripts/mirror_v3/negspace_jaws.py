"""Mirror v4.5 — True Negative-Space & Two-Plane Silhouette-Carved Jaws / Beaks.

Core craft principle (Monument Valley x Kurzgesagt x Duolingo cut-paper):
A mouth is NOT a dark stripe pasted onto an unbroken face blob. It is the
PHYSICAL BOUNDARY and NEGATIVE SPACE between two sculpted tonal planes:
  - Upper Snout / Lip Cushion (sunlit primary plane)
  - Lower Jaw / Chin (subtly cooler/deeper shaded plane tucked beneath)
  - Open expressions hinge the lower jaw / lower mandible downward, opening
    REAL transparent negative space right out of the outer silhouette!
"""

from __future__ import annotations

from .geometry import cubic, ellipse_d, line, move, quad
from .schema import Prim, lin_grad, shift_hex


def two_plane_split_beak(
    hx: float,
    hy: float,
    tip_x: float,
    tip_y: float,
    upper_col: str,
    lower_col: str,
    height_up: float,
    height_dn: float,
    expr: str = "calm_warm",
    hook_dn: float = 0.0,
) -> list[Prim]:
    """Build a sculpted TWO-PLANE split bird beak with a genuine negative-space gap!

    Zero black pasted mouth stripes — the beak itself splits into a sunlit upper
    mandible and a shaded lower mandible that hinges open on laugh/surprise.
    """
    gap = 1.6
    hinge_drop = 0.0
    if expr == "laughing_crinkle":
        gap = 5.4
        hinge_drop = 4.6
    elif expr == "surprised_oh":
        gap = 4.0
        hinge_drop = 3.2
    elif expr == "determined":
        gap = 1.0

    # Deep recessed inner mouth wall (ONLY visible when hinged open!)
    out: list[Prim] = []
    if expr in ("laughing_crinkle", "surprised_oh"):
        mid_x = (hx + tip_x) * 0.52
        out.append(Prim(
            d=f"{move(hx, hy - 0.5)} {quad(mid_x, tip_y + gap * 0.25, tip_x - 3.0, tip_y + gap * 0.15)} {line(tip_x - 3.0, tip_y + gap * 0.85)} {quad(mid_x, tip_y + gap + 1.5, hx, hy + hinge_drop)} Z",
            fill="#5C2838",
        ))
        out.append(Prim(
            d=f"{move(hx + 3.0, hy + hinge_drop * 0.55)} {quad(mid_x - 1.0, tip_y + gap * 0.45, tip_x - 7.0, tip_y + gap * 0.8)} {quad(mid_x, tip_y + gap * 1.05, hx + 3.0, hy + hinge_drop * 0.9)} Z",
            fill="#DA7674",
        ))

    # Sunlit UPPER mandible shape
    up_d = (
        f"{move(hx, hy - height_up)} "
        f"{cubic(hx + (tip_x - hx) * 0.45, hy - height_up * 1.08, tip_x - 2.0, tip_y - height_up * 0.35, tip_x, tip_y + hook_dn)} "
        f"{quad((hx + tip_x) * 0.5, tip_y - gap * 0.22, hx, hy - 0.6)} Z"
    )
    out.append(Prim(d=up_d, grad=lin_grad(hx, hy - height_up, tip_x, tip_y, shift_hex(upper_col, 0.14), upper_col, shift_hex(upper_col, -0.08))))

    # Cooler shaded LOWER mandible shape separated by crisp real NEGATIVE SPACE!
    lt_y = tip_y + gap + hook_dn * 0.35
    lh_y = hy + 0.6 + hinge_drop * 0.42
    dn_d = (
        f"{move(hx, lh_y)} "
        f"{quad((hx + tip_x) * 0.5, tip_y + gap * 0.72, tip_x - 2.0, lt_y)} "
        f"{cubic(tip_x - 4.0, lt_y + height_dn * 0.65, hx + (tip_x - hx) * 0.45, lh_y + height_dn, hx, lh_y + height_dn * 0.82)} Z"
    )
    out.append(Prim(d=dn_d, fill=shift_hex(lower_col, -0.14)))
    return out


def hinged_jaw_mouth_wedge(
    hx: float,
    hy: float,
    lx: float,
    ly: float,
    chin_y: float,
    jaw_col: str,
    expr: str = "calm_warm",
    ctrl_bias: float = 0.0,
) -> list[Prim]:
    """Carve a TRUE two-plane negative-space jaw separation at `hx,hy -> lx,ly`!

    - Closed (`calm_warm`, `joyful_smile`, `determined`, etc.):
      Sculpts a subtly shaded lower-jaw plane tucked beneath an overhanging
      lip edge + a delicate soft-toned silhouette lip-notch wedge at `lx, ly`
      (ZERO harsh black ink stripe!).
    - Open (`laughing_crinkle`, `surprised_oh`):
      Pivots a recessed lower-jaw wedge downward, exposing a genuine notched
      mouth interior + soft coral tongue cushion resting on the lower jaw!
    """
    mx, my = (hx + lx) * 0.5, (hy + ly) * 0.5
    span = max(8.0, lx - hx)
    shade = shift_hex(jaw_col, -0.15)
    deep_shade = shift_hex(jaw_col, -0.28)

    if expr == "laughing_crinkle":
        drop = max(5.2, min(9.8, chin_y - max(hy, ly) - 1.2))
        return [
            # Hinged recessed lower jaw wall (slightly darker plane!)
            Prim(d=f"{move(hx, hy - 0.5)} {quad(mx, my + drop + 2.8, lx - 1.0, ly + drop * 0.72)} {cubic(lx - 4.0, min(chin_y + 1.0, ly + drop + 3.0), hx + span * 0.25, min(chin_y + 1.0, hy + drop + 3.0), hx, hy + drop * 0.9)} Z", fill=shade),
            # Real recessed mouth cavity tucked cleanly between upper lip overhang & hinged jaw
            Prim(d=f"{move(hx + 1.0, hy)} {quad(mx, my - 0.6, lx, ly)} {cubic(lx - 2.0, ly + drop * 0.68, hx + span * 0.35, hy + drop * 0.78, hx + 1.0, hy)} Z", fill="#542232"),
            # Nested coral tongue resting gently on lower jaw floor
            Prim(d=f"{move(hx + span * 0.22, hy + drop * 0.54)} {quad(mx + 1.0, my + drop * 0.22, lx - span * 0.16, ly + drop * 0.44)} {quad(mx, my + drop * 0.68, hx + span * 0.22, hy + drop * 0.54)} Z", fill="#DF7876"),
        ]

    if expr == "surprised_oh":
        drop = max(4.4, min(7.6, chin_y - max(hy, ly) - 1.5))
        return [
            # Hinged lower jaw tilted cleanly downward with front silhouette opening!
            Prim(d=f"{move(hx + span * 0.30, hy + 0.5)} {quad(lx - span * 0.25, ly + drop * 0.95, lx - 1.0, ly + drop * 0.62)} {quad(lx - span * 0.32, min(chin_y, ly + drop + 2.2), hx + span * 0.26, min(chin_y, hy + drop + 1.8))} Z", fill=shade),
            Prim(d=f"{move(hx + span * 0.34, hy + 0.4)} {quad(lx - span * 0.22, ly - 0.4, lx, ly + 0.4)} {cubic(lx - 2.0, ly + drop * 0.62, hx + span * 0.48, ly + drop * 0.72, hx + span * 0.34, hy + 0.4)} Z", fill="#542232"),
            Prim(d=f"{move(hx + span * 0.46, ly + drop * 0.48)} {quad(lx - span * 0.24, ly + drop * 0.24, lx - 3.2, ly + drop * 0.46)} {quad(lx - span * 0.30, ly + drop * 0.62, hx + span * 0.46, ly + drop * 0.48)} Z", fill="#DF7876"),
        ]

    # Closed / subtle tonal two-plane jaw separation (ZERO heavy black ink stripes!)
    tilt = -1.6 if expr == "determined" else (1.1 if expr == "joyful_smile" else 0.0)
    lip_mid_y = min(chin_y - 3.0, my + ctrl_bias * 0.75 + tilt)
    notch_h = 2.0 if expr in ("calm_warm", "joyful_smile") else 1.4
    # Recessed lower-jaw/chin plane sitting beneath the overhanging upper lip
    chin_d = (
        f"{move(hx, hy)} {quad(mx, lip_mid_y, lx, ly + tilt * 0.5)} "
        f"{cubic(lx - 3.0, min(chin_y, ly + 5.6), hx + span * 0.30, min(chin_y, hy + 5.8), hx, min(chin_y, hy + 4.8))} Z"
    )
    # Soft recessed lip-shadow crease right under the upper-lip overhang (NOT a black wire line!)
    crease_d = (
        f"{move(hx + 1.5, hy)} {quad(mx, lip_mid_y - 0.2, lx, ly + tilt * 0.5)} "
        f"{quad(mx, lip_mid_y + notch_h, hx + 1.5, hy + 0.9)} Z"
    )
    return [
        Prim(d=chin_d, fill=shade, opacity=0.72),
        Prim(d=crease_d, fill=deep_shade, opacity=0.86),
    ]


def front_cutpaper_cushion_mouth(
    cx: float,
    ly: float,
    chin_y: float,
    half_w: float,
    upper_col: str,
    expr: str = "calm_warm",
    cleft: bool = False,
) -> list[Prim]:
    """Scandinavian cut-paper FRONT mouth: twin sunlit upper-lip cushions over a
    recessed shaded chin plane + crisp subtle tonal notch (NO black cartoon `W`!).
    """
    shade = shift_hex(upper_col, -0.18)
    deep = shift_hex(upper_col, -0.32)
    lit = shift_hex(upper_col, 0.08)

    if expr == "laughing_crinkle":
        h = max(4.8, min(10.5, chin_y - ly - 1.5))
        return [
            Prim(d=f"{move(cx - half_w, ly - 0.6)} {cubic(cx - half_w * 0.5, ly + h, cx + half_w * 0.5, ly + h, cx + half_w, ly - 0.6)} {quad(cx, ly + 1.2, cx - half_w, ly - 0.6)} Z", fill="#542232"),
            Prim(d=f"{move(cx - half_w * 0.56, ly + h * 0.72)} {quad(cx, ly + h * 0.26, cx + half_w * 0.56, ly + h * 0.72)} {quad(cx, ly + h * 0.92, cx - half_w * 0.56, ly + h * 0.72)} Z", fill="#DF7876"),
            # Overhanging twin sunlit upper-lip cushions sitting lightly over open mouth!
            Prim(d=ellipse_d(cx - half_w * 0.42, ly - 2.4, half_w * 0.46, 3.2), fill=lit, opacity=0.88),
            Prim(d=ellipse_d(cx + half_w * 0.42, ly - 2.4, half_w * 0.46, 3.2), fill=lit, opacity=0.88),
        ]

    if expr == "surprised_oh":
        ry = max(3.6, min(5.4, (chin_y - ly) * 0.44))
        rx = max(3.6, min(5.8, half_w * 0.48))
        return [
            Prim(d=ellipse_d(cx, ly + ry * 0.58 + 0.8, rx + 1.4, ry + 1.1), fill=shade, opacity=0.68),
            Prim(d=ellipse_d(cx, ly + ry * 0.48, rx, ry), fill="#542232"),
            Prim(d=ellipse_d(cx, ly + ry * 0.80, rx * 0.64, ry * 0.36), fill="#DF7876"),
        ]

    if expr == "determined":
        return [
            Prim(d=f"{move(cx - half_w * 0.78, ly + 0.6)} {quad(cx, ly - 1.0, cx + half_w * 0.78, ly + 0.6)} {quad(cx, ly + 1.2, cx - half_w * 0.78, ly + 0.6)} Z", fill=deep, opacity=0.82),
            Prim(d=ellipse_d(cx, min(chin_y - 2.0, ly + 3.4), half_w * 0.52, 2.2), fill=shade, opacity=0.55),
        ]

    # Soft recessed chin/lower-lip plane + overhanging twin sunlit upper-lip cushions!
    smile_dip = 3.2 if expr == "joyful_smile" else 2.0
    out = [
        # Recessed shaded lower-lip shadow crescent peeking cleanly beneath the upper lip cushions!
        Prim(d=f"{move(cx - half_w * 0.82, ly - 0.8)} {quad(cx, min(chin_y - 1.0, ly + smile_dip + 3.0), cx + half_w * 0.82, ly - 0.8)} {quad(cx, min(chin_y - 2.0, ly + smile_dip + 0.4), cx - half_w * 0.82, ly - 0.8)} Z", fill=deep, opacity=0.82),
        Prim(d=ellipse_d(cx, min(chin_y - 1.8, ly + smile_dip + 2.8), half_w * 0.48, 2.4), fill=shade, opacity=0.45),
    ]
    if cleft:
        # Camelid / lagomorph Y-cleft twin sunlit cushions parting gracefully at center!
        out.append(Prim(d=f"{move(cx - 1.2, ly - 6.0)} {line(cx + 1.2, ly - 6.0)} {line(cx + 0.9, ly + 0.8)} {line(cx - 0.9, ly + 0.8)} Z", fill=deep, opacity=0.78))
        out.append(Prim(d=ellipse_d(cx - half_w * 0.44, ly - 1.6, half_w * 0.46, 3.3), fill=lit, opacity=0.92))
        out.append(Prim(d=ellipse_d(cx + half_w * 0.44, ly - 1.6, half_w * 0.46, 3.3), fill=lit, opacity=0.92))
    return out
