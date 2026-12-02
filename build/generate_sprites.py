import os
import math
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

PROJECT_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(PROJECT_ROOT, "mod", "textures")
MOD_DIR = os.path.join(PROJECT_ROOT, "mod")
os.makedirs(OUT_DIR, exist_ok=True)

# Exact Space Haven isometric compass angles:
# D1 (Down-Left), D2 (Down), D6 (Right), D7 (Up-Left), D8 (Up)
ZERG_DIRS = [
    ("d1", 180.0),
    ("d2", -135.0),
    ("d6", -45.0),
    ("d7", 90.0),
    ("d8", 45.0),
]


# ==============================================================================
# VECTORIZED 3D SIGNED-DISTANCE-FIELD (SDF) ISOMETRIC PIXEL-ART RAYMARCHER
# ==============================================================================
class SDFScene:
    """
    Smooth-blended organic 3D primitives in local Zerg coordinates:
      X = forward, Y = right, Z = up
    """
    def __init__(self):
        self.ops = []

    def sphere(self, cx, cy, cz, r, color, k=0.0, emissive=False, bumps=0.0):
        self.ops.append(("sphere", (cx, cy, cz, r, bumps), color, k, emissive))

    def ellipsoid(self, cx, cy, cz, rx, ry, rz, color, k=0.0, emissive=False):
        self.ops.append(("ellipsoid", (cx, cy, cz, rx, ry, rz), color, k, emissive))

    def capsule(self, ax, ay, az, bx, by, bz, r, color, k=0.0, emissive=False, mirror=False):
        self.ops.append(("capsule", (ax, ay, az, bx, by, bz, r), color, k, emissive))
        if mirror:
            self.ops.append(("capsule", (ax, -ay, az, bx, -by, bz, r), color, k, emissive))

    def tapered(self, ax, ay, az, bx, by, bz, ra, rb, color, k=0.0, emissive=False, mirror=False):
        self.ops.append(("tapered", (ax, ay, az, bx, by, bz, ra, rb), color, k, emissive))
        if mirror:
            self.ops.append(("tapered", (ax, -ay, az, bx, -by, bz, ra, rb), color, k, emissive))


def eval_scene(scene, px, py, pz):
    d_acc = np.full_like(px, 999.0)
    cr = np.zeros_like(px)
    cg = np.zeros_like(px)
    cb = np.zeros_like(px)
    em = np.zeros_like(px)

    for kind, params, col, k, is_em in scene.ops:
        if kind == "sphere":
            cx, cy, cz, r, bumps = params
            dx, dy, dz = px - cx, py - cy, pz - cz
            d = np.sqrt(dx * dx + dy * dy + dz * dz + 1e-8) - r
            if bumps > 0.0:
                d = d + bumps * np.sin(dx * 0.65) * np.sin(dy * 0.65) * np.sin(dz * 0.65)
        elif kind == "ellipsoid":
            cx, cy, cz, rx, ry, rz = params
            qx, qy, qz = (px - cx) / rx, (py - cy) / ry, (pz - cz) / rz
            k0 = np.sqrt(qx * qx + qy * qy + qz * qz + 1e-8)
            k1 = np.sqrt(qx * qx / (rx * rx) + qy * qy / (ry * ry) + qz * qz / (rz * rz) + 1e-8)
            d = k0 * (k0 - 1.0) / (k1 + 1e-6)
        elif kind == "capsule":
            ax, ay, az, bx, by, bz, r = params
            pax, pay, paz = px - ax, py - ay, pz - az
            bax, bay, baz = bx - ax, by - ay, bz - az
            b2 = bax * bax + bay * bay + baz * baz + 1e-8
            h = np.clip((pax * bax + pay * bay + paz * baz) / b2, 0.0, 1.0)
            ux, uy, uz = pax - bax * h, pay - bay * h, paz - baz * h
            d = np.sqrt(ux * ux + uy * uy + uz * uz + 1e-8) - r
        else:
            ax, ay, az, bx, by, bz, ra, rb = params
            pax, pay, paz = px - ax, py - ay, pz - az
            bax, bay, baz = bx - ax, by - ay, bz - az
            b2 = bax * bax + bay * bay + baz * baz + 1e-8
            h = np.clip((pax * bax + pay * bay + paz * baz) / b2, 0.0, 1.0)
            ux, uy, uz = pax - bax * h, pay - bay * h, paz - baz * h
            r_interp = ra + (rb - ra) * h
            d = np.sqrt(ux * ux + uy * uy + uz * uz + 1e-8) - r_interp

        r_c, g_c, b_c = col[0] / 255.0, col[1] / 255.0, col[2] / 255.0
        em_val = 1.0 if is_em else 0.0

        if k > 0.001:
            h_blend = np.clip(0.5 + 0.5 * (d_acc - d) / k, 0.0, 1.0)
            d_new = d_acc * (1.0 - h_blend) + d * h_blend - k * h_blend * (1.0 - h_blend)
            cr = cr * (1.0 - h_blend) + r_c * h_blend
            cg = cg * (1.0 - h_blend) + g_c * h_blend
            cb = cb * (1.0 - h_blend) + b_c * h_blend
            em = em * (1.0 - h_blend) + em_val * h_blend
            d_acc = d_new
        else:
            mask = d < d_acc
            d_acc = np.where(mask, d, d_acc)
            cr = np.where(mask, r_c, cr)
            cg = np.where(mask, g_c, cg)
            cb = np.where(mask, b_c, cb)
            em = np.where(mask, em_val, em)

    return d_acc, cr, cg, cb, em


def render_sdf_isometric(
    scene,
    angle_deg,
    w_out,
    h_out,
    scale=1.05,
    cy_ratio=0.78,
    outline_rgb=(18, 8, 24),
    rim_rgb=(0.55, 0.20, 0.78),
    return_emissive=False,
):
    W, H = w_out, h_out
    u_grid, v_grid = np.meshgrid(np.arange(W, dtype=np.float32), np.arange(H, dtype=np.float32))
    sx = (u_grid - W * 0.5) / scale
    sy_up = (H * cy_ratio - v_grid) / scale

    rd_w = np.array([0.54, 0.54, -0.645], dtype=np.float32)
    rd_w /= np.linalg.norm(rd_w)
    right_w = np.array([0.70710678, -0.70710678, 0.0], dtype=np.float32)
    up_w = np.cross(right_w, rd_w)
    up_w /= np.linalg.norm(up_w)

    rad = math.radians(-angle_deg)
    ca, sa = math.cos(rad), math.sin(rad)

    def to_local(vec):
        return np.array([vec[0] * ca - vec[1] * sa, vec[0] * sa + vec[1] * ca, vec[2]], dtype=np.float32)

    rd = to_local(rd_w)
    r_vec = to_local(right_w)
    u_vec = to_local(up_w)

    ro_x = sx * r_vec[0] + sy_up * u_vec[0] - rd[0] * 46.0
    ro_y = sx * r_vec[1] + sy_up * u_vec[1] - rd[1] * 46.0
    ro_z = sx * r_vec[2] + sy_up * u_vec[2] - rd[2] * 46.0 + 16.0

    t = np.zeros_like(sx)
    hit = np.zeros_like(sx, dtype=bool)

    for _ in range(34):
        px = ro_x + rd[0] * t
        py = ro_y + rd[1] * t
        pz = ro_z + rd[2] * t
        d, _, _, _, _ = eval_scene(scene, px, py, pz)
        newly_hit = (~hit) & (d < 0.22)
        hit |= newly_hit
        active = (~hit) & (t < 96.0)
        t = np.where(active, t + np.maximum(d * 0.86, 0.25), t)

    px = ro_x + rd[0] * t
    py = ro_y + rd[1] * t
    pz = ro_z + rd[2] * t
    _, cr, cg, cb, em = eval_scene(scene, px, py, pz)

    eps = 0.35
    d_xp, _, _, _, _ = eval_scene(scene, px + eps, py, pz)
    d_xm, _, _, _, _ = eval_scene(scene, px - eps, py, pz)
    d_yp, _, _, _, _ = eval_scene(scene, px, py + eps, pz)
    d_ym, _, _, _, _ = eval_scene(scene, px, py - eps, pz)
    d_zp, _, _, _, _ = eval_scene(scene, px, py, pz + eps)
    d_zm, _, _, _, _ = eval_scene(scene, px, py, pz - eps)

    nx = d_xp - d_xm
    ny = d_yp - d_ym
    nz = d_zp - d_zm
    nlen = np.sqrt(nx * nx + ny * ny + nz * nz + 1e-8)
    nx, ny, nz = nx / nlen, ny / nlen, nz / nlen

    # Key light (top-left) + cool bioluminescent fill
    l_key = to_local(np.array([-0.55, -0.35, 0.76], dtype=np.float32))
    l_key /= np.linalg.norm(l_key)
    l_fill = to_local(np.array([0.55, 0.55, 0.45], dtype=np.float32))
    l_fill /= np.linalg.norm(l_fill)

    ndotl = np.clip(nx * l_key[0] + ny * l_key[1] + nz * l_key[2], 0.0, 1.0)
    fill = np.clip(nx * l_fill[0] + ny * l_fill[1] + nz * l_fill[2], 0.0, 1.0)
    view_dot = np.clip(-(nx * rd[0] + ny * rd[1] + nz * rd[2]), 0.0, 1.0)
    rim = np.power(1.0 - view_dot, 2.2)

    # Chitinous specular highlight (glossy wet organic Zerg carapace!)
    hx, hy, hz = l_key[0] - rd[0], l_key[1] - rd[1], l_key[2] - rd[2]
    hlen = math.sqrt(hx * hx + hy * hy + hz * hz) + 1e-8
    hx, hy, hz = hx / hlen, hy / hlen, hz / hlen
    spec = np.power(np.clip(nx * hx + ny * hy + nz * hz, 0.0, 1.0), 14.0) * 0.32

    shade = 0.28 + 0.78 * ndotl + 0.16 * fill
    r_out = cr * shade + rim * rim_rgb[0] * 0.28 + spec * 0.95
    g_out = cg * shade + rim * rim_rgb[1] * 0.28 + spec * 0.85
    b_out = cb * shade + rim * rim_rgb[2] * 0.28 + spec * 1.0

    # Emissive bio-glow overrides shading
    r_out = r_out * (1.0 - em) + cr * 1.25 * em
    g_out = g_out * (1.0 - em) + cg * 1.25 * em
    b_out = b_out * (1.0 - em) + cb * 1.25 * em

    rgba = np.zeros((H, W, 4), dtype=np.uint8)
    rgba[..., 0] = np.where(hit, np.clip(r_out * 255.0, 0, 255), 0).astype(np.uint8)
    rgba[..., 1] = np.where(hit, np.clip(g_out * 255.0, 0, 255), 0).astype(np.uint8)
    rgba[..., 2] = np.where(hit, np.clip(b_out * 255.0, 0, 255), 0).astype(np.uint8)
    rgba[..., 3] = np.where(hit, 255, 0).astype(np.uint8)

    # Crisp 1px Space Haven dark organic outline
    dilated = np.zeros_like(hit)
    dilated[1:, :] |= hit[:-1, :]
    dilated[:-1, :] |= hit[1:, :]
    dilated[:, 1:] |= hit[:, :-1]
    dilated[:, :-1] |= hit[:, 1:]
    outline = dilated & (~hit)
    rgba[outline, 0] = outline_rgb[0]
    rgba[outline, 1] = outline_rgb[1]
    rgba[outline, 2] = outline_rgb[2]
    rgba[outline, 3] = 240

    img = Image.fromarray(rgba, "RGBA")

    if not return_emissive:
        return img

    lit_rgba = np.zeros((H, W, 4), dtype=np.uint8)
    em_mask = hit & (em > 0.25)
    lit_rgba[..., 0] = np.where(em_mask, np.clip(cr * 255.0 * 1.15, 0, 255), 0).astype(np.uint8)
    lit_rgba[..., 1] = np.where(em_mask, np.clip(cg * 255.0 * 1.15, 0, 255), 0).astype(np.uint8)
    lit_rgba[..., 2] = np.where(em_mask, np.clip(cb * 255.0 * 1.15, 0, 255), 0).astype(np.uint8)
    lit_rgba[..., 3] = np.where(em_mask, np.clip(em * 255.0, 0, 255), 0).astype(np.uint8)
    lit_img = Image.fromarray(lit_rgba, "RGBA")
    glow = lit_img.filter(ImageFilter.GaussianBlur(radius=1.6))
    lit_out = Image.alpha_composite(glow, lit_img)
    return img, lit_out


# ==============================================================================
# ZERG PALETTE (Classic StarCraft Purple Chitin + Carapace Bone + Acid Green)
# ==============================================================================
C_CHITIN_DARK = (72, 34, 96)
C_CHITIN_MID = (114, 52, 146)
C_CHITIN_LIGHT = (152, 78, 184)
C_FLESH_PURPLE = (132, 46, 108)
C_FLESH_PINK = (176, 68, 134)
C_BONE = (212, 192, 148)
C_BONE_DARK = (158, 136, 98)
C_ACID_GLOW = (118, 255, 86)
C_EYE_AMBER = (255, 212, 54)
C_CREEP_GLOW = (224, 78, 255)
C_WING_GLOW = (182, 148, 232)


# ==============================================================================
# 1) ZERGLING ("Zergnídeo")
# ==============================================================================
def build_zergling_scene(phase=0, attack=False):
    s = SDFScene()
    stride = 2.6 if phase == 0 else -2.6
    lunge = 3.2 if attack else 0.0

    # Hunched muscular carapace torso & abdomen
    s.ellipsoid(-1.0 + lunge * 0.4, 0.0, 10.5, 6.2, 4.2, 3.8, C_CHITIN_MID, k=1.6)
    s.ellipsoid(-6.5, 0.0, 9.2, 4.8, 3.4, 3.0, C_CHITIN_DARK, k=1.8)
    # Segmented tail curving up
    s.tapered(-9.5, 0.0, 8.8, -14.5, 0.0, 12.2, 2.2, 0.7, C_CHITIN_DARK, k=1.2)
    # Dorsal bone carapace plates / ridges
    s.ellipsoid(-0.5 + lunge * 0.3, 0.0, 13.6, 4.5, 2.8, 1.5, C_BONE_DARK, k=0.8)
    s.tapered(-2.5, 2.4, 13.4, -7.2, 5.2, 16.5, 1.4, 0.4, C_BONE, k=0.5, mirror=True)
    # Predator head & mandibles
    s.ellipsoid(5.5 + lunge, 0.0, 11.2, 3.8, 3.0, 2.8, C_CHITIN_LIGHT, k=1.2)
    s.tapered(7.8 + lunge, 1.6, 10.2, 11.2 + lunge, 0.9, 9.2, 1.1, 0.35, C_BONE, k=0.3, mirror=True)
    # Glowing yellow-amber Zerg eyes
    s.sphere(7.6 + lunge, 1.5, 12.4, 0.85, C_EYE_AMBER, k=0.1, emissive=True)
    s.sphere(7.6 + lunge, -1.5, 12.4, 0.85, C_EYE_AMBER, k=0.1, emissive=True)
    # Scythe foreclaws (iconic Zergling sickle blades!)
    claw_z = 12.5 if attack else 8.2
    claw_x = 12.5 + lunge if attack else 9.5
    s.tapered(3.2 + lunge * 0.5, 4.0, 10.5, 6.2 + lunge, 6.2, claw_z + 1.5, 1.4, 0.9, C_CHITIN_MID, k=0.8, mirror=True)
    s.tapered(6.2 + lunge, 6.2, claw_z + 1.5, claw_x, 3.2, claw_z - 3.5, 1.0, 0.3, C_BONE, k=0.3, mirror=True)
    # Agile hind legs
    s.tapered(-4.5, 3.6, 8.8, -6.5 + stride, 5.6, 4.5, 1.6, 1.1, C_CHITIN_DARK, k=0.8, mirror=True)
    s.tapered(-6.5 + stride, 5.6, 4.5, -3.5 + stride, 5.4, 1.2, 1.1, 0.6, C_BONE_DARK, k=0.4, mirror=True)
    # Front running legs
    s.tapered(2.0, 3.4, 8.5, 3.8 - stride * 0.7, 5.2, 1.5, 1.2, 0.6, C_CHITIN_DARK, k=0.6, mirror=True)
    return s


# ==============================================================================
# 2) HYDRALISK ("Hidralisca")
# ==============================================================================
def build_hydralisk_scene(phase=0, attack=False):
    s = SDFScene()
    sway = 1.6 if phase == 0 else -1.6
    lunge = 2.5 if attack else 0.0

    # Coiled serpentine lower body (classic legless Hydralisk slither!)
    s.capsule(-8.5, sway, 3.2, -3.0, -sway * 0.6, 3.8, 3.4, C_CHITIN_DARK, k=1.8)
    s.capsule(-3.0, -sway * 0.6, 3.8, 1.5, 0.0, 6.2, 3.6, C_CHITIN_MID, k=1.8)
    s.tapered(-8.5, sway, 3.2, -13.5, -sway, 2.2, 2.8, 0.8, C_CHITIN_DARK, k=1.2)

    # Erect armored cobra-like torso
    s.capsule(0.5, 0.0, 7.0, 2.5 + lunge * 0.4, 0.0, 17.5, 4.2, C_CHITIN_MID, k=2.0)
    # Flared bone-crested Hydralisk hood / carapace shield!
    s.ellipsoid(0.6 + lunge * 0.3, 0.0, 20.5, 3.2, 7.6, 5.2, C_CHITIN_LIGHT, k=1.4)
    s.tapered(0.5 + lunge * 0.3, 5.5, 22.0, -2.2, 8.4, 26.2, 2.1, 0.5, C_BONE, k=0.5, mirror=True)
    s.tapered(0.0 + lunge * 0.3, 2.8, 23.5, -2.8, 4.4, 27.6, 1.8, 0.45, C_BONE, k=0.5, mirror=True)
    # Head + venomous spine maw
    s.ellipsoid(4.8 + lunge, 0.0, 21.0, 3.6, 3.2, 3.0, C_CHITIN_DARK, k=1.0)
    s.sphere(7.2 + lunge, 0.0, 20.2, 1.5, C_ACID_GLOW, k=0.3, emissive=True)
    s.sphere(6.6 + lunge, 1.8, 22.0, 0.85, C_EYE_AMBER, k=0.1, emissive=True)
    s.sphere(6.6 + lunge, -1.8, 22.0, 0.85, C_EYE_AMBER, k=0.1, emissive=True)
    # Twin massive scythe-blades
    arm_x = 11.8 + lunge if attack else 8.8
    arm_z = 16.5 if attack else 13.2
    s.tapered(2.8, 4.6, 16.8, 6.2 + lunge, 7.6, 17.5, 1.9, 1.2, C_CHITIN_MID, k=0.8, mirror=True)
    s.tapered(6.2 + lunge, 7.6, 17.5, arm_x, 4.2, arm_z - 3.5, 1.4, 0.35, C_BONE, k=0.3, mirror=True)
    # Glowing bio-acid sacs on chest
    s.sphere(4.5, 2.2, 14.5, 1.25, C_ACID_GLOW, k=0.4, emissive=True)
    s.sphere(4.5, -2.2, 14.5, 1.25, C_ACID_GLOW, k=0.4, emissive=True)
    return s


# ==============================================================================
# 3) DRONE ("Zangão Zerg")
# ==============================================================================
def build_drone_scene(phase=0, attack=False):
    s = SDFScene()
    bob = 1.4 if phase == 0 else -1.2
    lunge = 2.0 if attack else 0.0

    # Hovering domed insectoid carapace
    s.ellipsoid(0.0, 0.0, 13.0 + bob, 6.8, 5.4, 4.6, C_CHITIN_MID, k=1.8)
    s.ellipsoid(-4.8, 0.0, 12.4 + bob, 4.8, 4.2, 3.8, C_FLESH_PURPLE, k=2.0)
    # Glowing bio-amber worker abdomen sac
    s.sphere(-7.5, 0.0, 11.8 + bob, 2.6, C_EYE_AMBER, k=0.6, emissive=True)
    # Dorsal bone shell segments
    s.ellipsoid(0.5, 0.0, 16.5 + bob, 4.6, 4.0, 1.5, C_BONE_DARK, k=0.8)
    s.ellipsoid(-3.2, 0.0, 15.8 + bob, 3.6, 3.4, 1.4, C_BONE, k=0.8)
    # Translucent hovering wings
    wing_z = 18.8 + bob if phase == 0 else 15.2 + bob
    s.tapered(-1.0, 4.5, 15.8 + bob, -6.5, 9.8, wing_z, 2.2, 0.6, C_WING_GLOW, k=0.4, mirror=True)
    # Head & harvesting mandibles
    s.ellipsoid(5.6 + lunge, 0.0, 12.2 + bob, 3.2, 3.0, 2.6, C_CHITIN_DARK, k=1.0)
    s.tapered(7.2 + lunge, 2.0, 11.2 + bob, 11.2 + lunge, 1.0, 9.8 + bob, 1.1, 0.35, C_BONE, k=0.3, mirror=True)
    s.sphere(7.5 + lunge, 1.4, 13.2 + bob, 0.85, C_ACID_GLOW, k=0.1, emissive=True)
    s.sphere(7.5 + lunge, -1.4, 13.2 + bob, 0.85, C_ACID_GLOW, k=0.1, emissive=True)
    # Hanging worker tendrils underneath
    s.tapered(1.5, 3.2, 9.5 + bob, 2.5, 4.5, 5.2 + bob, 1.1, 0.4, C_FLESH_PINK, k=0.5, mirror=True)
    s.tapered(-2.5, 3.0, 9.2 + bob, -3.5, 4.2, 5.5 + bob, 1.1, 0.4, C_FLESH_PINK, k=0.5, mirror=True)
    return s


# ==============================================================================
# 4) COLMEIA ZERG / HATCHERY-HIVE
# ==============================================================================
def build_hatchery_scene():
    s = SDFScene()
    # Massive pulsating organic Creep foundation
    s.ellipsoid(0.0, 0.0, 4.0, 19.5, 19.5, 5.2, C_CHITIN_DARK, k=2.5)
    # Main domed Zerg Hatchery carapace
    s.ellipsoid(0.0, 0.0, 11.0, 14.5, 14.5, 9.5, C_CHITIN_MID, k=2.8)
    # Glowing central Hive Maw / Larva Spawning Pool
    s.ellipsoid(0.0, 0.0, 16.2, 6.2, 6.2, 4.5, C_CREEP_GLOW, k=1.2, emissive=True)
    s.sphere(0.0, 0.0, 19.5, 3.0, C_ACID_GLOW, k=0.8, emissive=True)

    # 6 curving bone carapace ribs arching over the Hatchery dome (iconic StarCraft look!)
    for idx in range(6):
        ang = math.radians(idx * 60.0 + 15.0)
        ca, sa = math.cos(ang), math.sin(ang)
        s.tapered(ca * 16.5, sa * 16.5, 4.5, ca * 11.5, sa * 11.5, 17.0, 2.6, 1.5, C_BONE_DARK, k=0.8)
        s.tapered(ca * 11.5, sa * 11.5, 17.0, ca * 5.8, sa * 5.8, 22.8, 1.6, 0.55, C_BONE, k=0.5)
        # Glowing bioluminescent sac tucked between ribs
        ang2 = ang + math.radians(30.0)
        s.sphere(math.cos(ang2) * 12.2, math.sin(ang2) * 12.2, 9.5, 2.5, C_CREEP_GLOW, k=0.7, emissive=True)
    return s


# ==============================================================================
# 5) TENTÁCULO DE ATAQUE / SPINE CRAWLER
# ==============================================================================
def build_tentacle_scene():
    s = SDFScene()
    # Rooted fleshy purple-violet organic base anchored into Creep
    s.ellipsoid(0.0, 0.0, 4.2, 12.5, 12.5, 4.6, C_CHITIN_DARK, k=2.2)
    s.ellipsoid(0.0, 0.0, 7.2, 8.8, 8.8, 5.2, C_FLESH_PURPLE, k=2.0)

    # 4 gripping root legs anchoring the Spine Crawler
    for idx in range(4):
        ang = math.radians(idx * 90.0 + 45.0)
        ca, sa = math.cos(ang), math.sin(ang)
        s.tapered(ca * 6.5, sa * 6.5, 6.2, ca * 13.8, sa * 13.8, 1.8, 2.4, 0.9, C_CHITIN_MID, k=1.0)
        s.sphere(ca * 8.5, sa * 8.5, 7.6, 1.7, C_CREEP_GLOW, k=0.5, emissive=True)

    # Towering, coiled S-curve muscular Spine Crawler attack tentacle!
    s.tapered(0.0, 0.0, 9.5, -3.5, -2.0, 17.5, 4.2, 3.0, C_FLESH_PINK, k=1.4)
    s.tapered(-3.5, -2.0, 17.5, 2.8, 2.5, 25.5, 3.0, 2.1, C_CHITIN_LIGHT, k=1.2)
    s.tapered(2.8, 2.5, 25.5, 9.5, 3.0, 23.0, 2.1, 1.3, C_FLESH_PINK, k=0.8)
    # Razor-sharp glowing bio-acid impaler spike tip!
    s.tapered(9.5, 3.0, 23.0, 15.8, 3.8, 20.5, 1.45, 0.32, C_BONE, k=0.3)
    s.sphere(10.5, 3.2, 22.8, 1.5, C_ACID_GLOW, k=0.3, emissive=True)
    # Dorsal barbed spikes along the tentacle spine
    s.tapered(-3.2, -1.8, 18.0, -7.2, -3.5, 20.5, 1.3, 0.35, C_BONE, k=0.3)
    s.tapered(1.8, 2.0, 25.0, 0.5, 1.5, 29.5, 1.2, 0.35, C_BONE, k=0.3)
    return s


# ==============================================================================
# 6) EGG SAC PROP & LEVIATHAN ROOF BIO-SAC
# ==============================================================================
def build_egg_sac_scene():
    s = SDFScene()
    s.ellipsoid(0.0, 0.0, 3.0, 10.5, 10.5, 3.2, C_CHITIN_DARK, k=1.6)
    s.ellipsoid(-3.2, 2.0, 8.5, 4.6, 4.2, 6.2, C_CHITIN_MID, k=1.4)
    s.ellipsoid(3.6, -2.4, 7.6, 4.2, 3.8, 5.4, C_FLESH_PURPLE, k=1.4)
    s.ellipsoid(0.5, 3.2, 6.8, 3.6, 3.4, 4.6, C_CHITIN_LIGHT, k=1.2)
    s.sphere(-3.2, 2.0, 11.2, 2.2, C_ACID_GLOW, k=0.5, emissive=True)
    s.sphere(3.6, -2.4, 9.8, 1.9, C_CREEP_GLOW, k=0.5, emissive=True)
    return s


def build_leviathan_roof_sac_scene():
    s = SDFScene()
    # Heavy organic Leviathan dorsal carapace ridge + glowing bio-plasma sacs
    s.ellipsoid(0.0, 0.0, 4.0, 15.0, 11.5, 5.5, C_CHITIN_DARK, k=2.2)
    s.ellipsoid(0.0, 0.0, 8.2, 11.2, 8.2, 4.8, C_CHITIN_MID, k=1.8)
    s.tapered(-10.0, 0.0, 9.5, 10.5, 0.0, 11.8, 2.6, 1.2, C_BONE_DARK, k=0.9)
    # Glowing dorsal Leviathan bio-sacs (visible from space!)
    s.sphere(-4.8, 4.5, 9.2, 3.0, C_CREEP_GLOW, k=0.6, emissive=True)
    s.sphere(-4.8, -4.5, 9.2, 3.0, C_CREEP_GLOW, k=0.6, emissive=True)
    s.sphere(4.5, 3.8, 8.8, 2.4, C_ACID_GLOW, k=0.6, emissive=True)
    s.sphere(4.5, -3.8, 8.8, 2.4, C_ACID_GLOW, k=0.6, emissive=True)
    return s


# ==============================================================================
# 7) CORPSE, PROJECTILES & ISOMETRIC CREEP FLOOR TILES
# ==============================================================================
def make_corpse(base_img):
    w, h = base_img.size
    squashed = base_img.resize((w, max(12, int(h * 0.52))), Image.Resampling.LANCZOS)
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    draw = ImageDraw.Draw(out)
    # Dark purple-green Zerg ichor puddle
    draw.ellipse([w * 0.14, h * 0.56, w * 0.86, h * 0.86], fill=(56, 20, 74, 215))
    draw.ellipse([w * 0.24, h * 0.62, w * 0.76, h * 0.82], fill=(74, 148, 52, 175))
    # Darken squashed body
    arr = np.array(squashed, dtype=np.float32)
    arr[..., :3] *= 0.62
    squashed_dark = Image.fromarray(arr.astype(np.uint8), "RGBA")
    out.alpha_composite(squashed_dark, (0, int(h * 0.36)))
    return out


def make_projectile_glow(w, h, core_rgb, halo_rgb, needle=False):
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    cx, cy = w // 2, h // 2
    if needle:
        draw.polygon([(cx - 10, cy), (cx + 12, cy - 3), (cx + 14, cy), (cx + 12, cy + 3)], fill=halo_rgb + (210,))
        draw.polygon([(cx - 6, cy), (cx + 10, cy - 1), (cx + 12, cy), (cx + 10, cy + 1)], fill=core_rgb + (255,))
    else:
        draw.ellipse([cx - 11, cy - 11, cx + 11, cy + 11], fill=halo_rgb + (165,))
        draw.ellipse([cx - 7, cy - 7, cx + 7, cy + 7], fill=core_rgb + (245,))
        draw.ellipse([cx - 3, cy - 3, cx + 3, cy + 3], fill=(255, 255, 255, 255))
    glow = img.filter(ImageFilter.GaussianBlur(radius=1.5))
    return Image.alpha_composite(glow, img)


def make_creep_tile(variant):
    """
    Generates 64x36 isometric Space Haven floor decals for Zerg Creep + matching fullLit glow layer.
    """
    W, H = 64, 36
    base = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    lit = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    db = ImageDraw.Draw(base)
    dl = ImageDraw.Draw(lit)

    # Isometric diamond bounds
    diamond = [(W // 2, 2), (W - 3, H // 2), (W // 2, H - 3), (3, H // 2)]
    if variant == "veins":
        db.polygon(diamond, fill=(48, 20, 68, 205))
        db.line([(12, 18), (28, 12), (46, 20), (54, 17)], fill=(122, 46, 152, 235), width=3)
        db.line([(20, 26), (34, 18), (44, 10)], fill=(154, 64, 188, 225), width=2)
        dl.line([(16, 18), (28, 13), (44, 19)], fill=(208, 72, 255, 195), width=2)
    elif variant == "flesh":
        db.polygon(diamond, fill=(62, 22, 78, 225))
        db.ellipse([16, 10, 48, 26], fill=(96, 36, 118, 230))
        db.ellipse([24, 13, 40, 23], fill=(138, 52, 152, 235))
        dl.ellipse([27, 15, 37, 21], fill=(214, 88, 245, 185))
    elif variant == "pool":
        db.polygon(diamond, fill=(46, 20, 64, 215))
        db.ellipse([14, 9, 50, 27], fill=(56, 122, 52, 225))
        db.ellipse([22, 12, 42, 24], fill=(98, 214, 72, 235))
        dl.ellipse([24, 14, 40, 22], fill=(132, 255, 92, 210))
    else:  # tumor (bioluminescent Creep Tumor node)
        db.polygon(diamond, fill=(58, 22, 78, 230))
        db.ellipse([18, 8, 46, 28], fill=(116, 44, 148, 245))
        db.ellipse([24, 11, 40, 24], fill=(178, 72, 218, 250))
        db.ellipse([28, 14, 36, 21], fill=(238, 132, 255, 255))
        dl.ellipse([22, 10, 42, 25], fill=(215, 86, 255, 225))
        dl.ellipse([27, 13, 37, 22], fill=(155, 255, 115, 235))

    lit = Image.alpha_composite(lit.filter(ImageFilter.GaussianBlur(radius=1.6)), lit)
    return base, lit


def generate_all():
    print("Gerando sprites 3D SDF isometricos do Enxame Zerg & Leviata...")

    # 1-3) Mobile Zerg units: Zergling, Hydralisk, Drone
    units = [
        ("zerg_zergling", build_zergling_scene, 56, 56, 1.05, 0.78),
        ("zerg_hydralisk", build_hydralisk_scene, 64, 68, 1.08, 0.80),
        ("zerg_drone", build_drone_scene, 58, 60, 1.05, 0.78),
    ]
    for prefix, builder, w, h, sc, cy in units:
        for d_name, ang in ZERG_DIRS:
            img1 = render_sdf_isometric(builder(phase=0, attack=False), ang, w, h, scale=sc, cy_ratio=cy)
            img2 = render_sdf_isometric(builder(phase=1, attack=False), ang, w, h, scale=sc, cy_ratio=cy)
            img_m = render_sdf_isometric(builder(phase=0, attack=True), ang, w, h, scale=sc, cy_ratio=cy)
            img1.save(os.path.join(OUT_DIR, f"{prefix}_walk_{d_name}.png"))
            img2.save(os.path.join(OUT_DIR, f"{prefix}_walk2_{d_name}.png"))
            img_m.save(os.path.join(OUT_DIR, f"{prefix}_melee_{d_name}.png"))
            if d_name == "d1":
                img1.save(os.path.join(OUT_DIR, f"{prefix}_datasheet.png"))
                make_corpse(img1).save(os.path.join(OUT_DIR, f"{prefix}_corpse.png"))

    # 4) Colmeia Zerg (Hatchery-Hive)
    h_img, h_lit = render_sdf_isometric(build_hatchery_scene(), -135.0, 96, 92, scale=1.28, cy_ratio=0.72, return_emissive=True)
    h_img.save(os.path.join(OUT_DIR, "zerg_hatchery_idle.png"))
    h_lit.save(os.path.join(OUT_DIR, "zerg_hatchery_lit.png"))
    h_img.save(os.path.join(OUT_DIR, "zerg_hatchery_datasheet.png"))
    make_corpse(h_img).save(os.path.join(OUT_DIR, "zerg_hatchery_corpse.png"))

    # 5) Tentáculo de Ataque (Spine Crawler)
    t_img, t_lit = render_sdf_isometric(build_tentacle_scene(), -135.0, 84, 88, scale=1.22, cy_ratio=0.76, return_emissive=True)
    t_img.save(os.path.join(OUT_DIR, "zerg_tentacle_idle.png"))
    t_lit.save(os.path.join(OUT_DIR, "zerg_tentacle_lit.png"))
    t_img.save(os.path.join(OUT_DIR, "zerg_tentacle_datasheet.png"))
    make_corpse(t_img).save(os.path.join(OUT_DIR, "zerg_tentacle_corpse.png"))

    # 6) Projectiles & Space Spore Pod
    make_projectile_glow(32, 16, (145, 255, 96), (52, 198, 42), needle=True).save(os.path.join(OUT_DIR, "zerg_hydra_spine.png"))
    make_projectile_glow(34, 18, (236, 214, 152), (176, 68, 224), needle=True).save(os.path.join(OUT_DIR, "zerg_tentacle_spike.png"))
    make_projectile_glow(34, 34, (196, 86, 255), (108, 255, 78), needle=False).save(os.path.join(OUT_DIR, "zerg_spore_pod.png"))
    make_projectile_glow(24, 24, (224, 92, 255), (112, 255, 86), needle=False).save(os.path.join(OUT_DIR, "zerg_spore_tactical.png"))

    # 7) Creep Floor Tiles, Egg Sac & Leviathan Dorsal Roof Bio-Sac
    for var in ("veins", "flesh", "pool", "tumor"):
        b_img, l_img = make_creep_tile(var)
        b_img.save(os.path.join(OUT_DIR, f"zerg_creep_{var}.png"))
        l_img.save(os.path.join(OUT_DIR, f"zerg_creep_{var}_lit.png"))

    e_img, e_lit = render_sdf_isometric(build_egg_sac_scene(), -135.0, 64, 64, scale=1.15, cy_ratio=0.76, return_emissive=True)
    e_img.save(os.path.join(OUT_DIR, "zerg_egg_sac.png"))
    e_lit.save(os.path.join(OUT_DIR, "zerg_egg_sac_lit.png"))

    r_img, r_lit = render_sdf_isometric(build_leviathan_roof_sac_scene(), -135.0, 80, 68, scale=1.22, cy_ratio=0.68, return_emissive=True)
    r_img.save(os.path.join(OUT_DIR, "zerg_leviathan_roof_sac.png"))
    r_lit.save(os.path.join(OUT_DIR, "zerg_leviathan_roof_sac_lit.png"))

    # 8) Mod Preview Banner (512x288)
    prev = Image.new("RGBA", (512, 288), (18, 8, 28, 255))
    dp = ImageDraw.Draw(prev)
    for y in range(288):
        c_r = int(20 + 26 * (y / 288.0))
        c_g = int(8 + 10 * (y / 288.0))
        c_b = int(34 + 38 * (y / 288.0))
        dp.line([(0, y), (512, y)], fill=(c_r, c_g, c_b, 255))
    dp.ellipse([130, 60, 382, 240], fill=(72, 22, 102, 130))
    prev.alpha_composite(h_img.resize((132, 126), Image.Resampling.LANCZOS), (190, 82))
    prev.alpha_composite(t_img.resize((104, 108), Image.Resampling.LANCZOS), (332, 112))
    prev.alpha_composite(
        Image.open(os.path.join(OUT_DIR, "zerg_hydralisk_datasheet.png")).resize((92, 98), Image.Resampling.LANCZOS),
        (96, 118),
    )
    prev.alpha_composite(
        Image.open(os.path.join(OUT_DIR, "zerg_zergling_datasheet.png")).resize((74, 74), Image.Resampling.LANCZOS),
        (28, 166),
    )
    prev.alpha_composite(
        Image.open(os.path.join(OUT_DIR, "zerg_drone_datasheet.png")).resize((76, 78), Image.Resampling.LANCZOS),
        (416, 152),
    )
    prev.convert("RGB").save(os.path.join(MOD_DIR, "preview.png"))
    prev.convert("RGB").save(os.path.join(PROJECT_ROOT, "preview.png"))

    total_pngs = len([f for f in os.listdir(OUT_DIR) if f.endswith(".png")])
    print(f"  -> {total_pngs} sprites PNG Zerg gerados com sucesso em {OUT_DIR}")


if __name__ == "__main__":
    generate_all()
