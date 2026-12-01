"""Builds Play Store graphics for FitNiti: icon (512), feature graphic (1024x500), framed phone screenshots (1080x1920)."""
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

shots_dir, out = sys.argv[1], sys.argv[2]
BG = (11, 15, 20)
GREEN = (46, 229, 140)
VIOLET = (163, 148, 255)
AMBER = (245, 181, 71)
WHITE = (238, 242, 246)
MUTED = (154, 166, 178)
BOLD = "C:/Windows/Fonts/segoeuib.ttf"
REG = "C:/Windows/Fonts/segoeui.ttf"


def font(path, size):
    return ImageFont.truetype(path, size)


def glow(size, centre, radius, color, alpha=110):
    layer = Image.new("RGBA", size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    x, y = centre
    d.ellipse([x - radius, y - radius, x + radius, y + radius], fill=color + (alpha,))
    return layer.filter(ImageFilter.GaussianBlur(radius * 0.45))


def logo(draw, s, ox, oy):
    """The launcher art (108-unit viewport), drawn with viewport units 14..94 mapped to s px."""
    k = s / 80.0
    p = lambda x, y: (ox + (x - 14) * k, oy + (y - 14) * k)
    r = 27 * k
    cx, cy = p(54, 54)
    # 270-degree arc from the top, clockwise, ending at the left (as in ic_launcher_foreground.xml).
    draw.arc([cx - r, cy - r, cx + r, cy + r], start=-90, end=180, fill=GREEN, width=max(2, int(4 * k)))
    for (x, y, w, h) in [(36, 50, 4, 8), (41, 45, 5, 18), (62, 45, 5, 18), (68, 50, 4, 8), (46, 52, 16, 4)]:
        a, b = p(x, y)
        c, e = p(x + w, y + h)
        draw.rectangle([a, b, c, e], fill=(232, 244, 242))


# ---------------------------------------------------------------- icon 512x512 (Play masks the corners itself)
icon = Image.new("RGB", (512, 512), BG)
icon.paste(glow((512, 512), (256, 256), 230, GREEN, 40), (0, 0), glow((512, 512), (256, 256), 230, GREEN, 40))
d = ImageDraw.Draw(icon)
logo(d, 512, 0, 0)
icon.save(f"{out}/icon-512.png")

# ---------------------------------------------------------------- feature graphic 1024x500
fg = Image.new("RGB", (1024, 500), BG)
for layer in [glow((1024, 500), (820, 160), 260, GREEN, 70), glow((1024, 500), (980, 470), 220, VIOLET, 60)]:
    fg.paste(layer, (0, 0), layer)
d = ImageDraw.Draw(fg)
# mountains, same shapes as the onboarding art
w, h = 1024, 500
back = [(600, 500), (670, 340), (740, 405), (830, 260), (920, 390), (980, 330), (1024, 360), (1024, 500)]
front = [(600, 500), (700, 390), (790, 460), (870, 340), (970, 470), (1024, 425), (1024, 500)]
d.polygon(back, fill=(110, 98, 190))
d.polygon(front, fill=(34, 170, 108))
d.ellipse([860, 105, 970, 215], fill=AMBER)
d.polygon([(870, 340), (850, 360), (893, 362)], fill=(235, 245, 240))
d.polygon([(700, 390), (681, 408), (721, 410)], fill=(235, 245, 240))
# logo mark and words
d.ellipse([60, 70, 150, 160], fill=GREEN)
d.polygon([(112, 84), (88, 120), (104, 120), (96, 146), (124, 106), (107, 106)], fill=BG)
d.text((168, 78), "FitNiti", font=font(BOLD, 64), fill=WHITE)
d.text((60, 210), "Train smarter.", font=font(BOLD, 58), fill=WHITE)
d.text((60, 280), "Live healthier.", font=font(BOLD, 58), fill=GREEN)
d.text((62, 372), "Plans · steps · food photos · AI coach", font=font(REG, 26), fill=MUTED)
fg.save(f"{out}/feature-graphic-1024x500.png")

# ---------------------------------------------------------------- framed screenshots 1080x1920 (9:16)
captions = [
    ("p02_home", "Your whole day at a glance", "Steps, active minutes, food and today's workout"),
    ("p07_train", "A weekly plan that fits you", "Built for your days, time and equipment"),
    ("p_rest", "Log sets. Rest on time.", "One tap per set, with a rest timer"),
    ("p04b_photo", "Snap your plate", "Calories, protein, carbs and fat from a photo"),
    ("p03_food", "Indian food, real portions", "Roti, katori, plate: ~180 foods built in"),
    ("p05_coach", "An AI coach, your own key", "Claude, OpenAI, Gemini and more. You confirm every change."),
    ("p08_activity", "Counts your steps", "With the phone's own sensor or Health Connect"),
]
W, H = 1080, 1920
for i, (name, title, sub) in enumerate(captions, 1):
    canvas = Image.new("RGB", (W, H), BG)
    g = glow((W, H), (W // 2, 120), 520, GREEN, 55)
    canvas.paste(g, (0, 0), g)
    d = ImageDraw.Draw(canvas)
    tf = font(BOLD, 64)
    sf = font(REG, 34)
    tw = d.textlength(title, font=tf)
    d.text(((W - tw) / 2, 90), title, font=tf, fill=WHITE)
    sw = d.textlength(sub, font=sf)
    if sw > W - 80:
        sf = font(REG, 30); sw = d.textlength(sub, font=sf)
    d.text(((W - sw) / 2, 180), sub, font=sf, fill=MUTED)
    shot = Image.open(f"{shots_dir}/{name}.png").convert("RGB")
    sh = 1600
    sw2 = int(shot.width * sh / shot.height)
    shot = shot.resize((sw2, sh), Image.LANCZOS)
    mask = Image.new("L", shot.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, sw2, sh], radius=56, fill=255)
    x, y = (W - sw2) // 2, 280
    d.rounded_rectangle([x - 6, y - 6, x + sw2 + 6, y + sh + 6], radius=62, fill=(38, 46, 56))
    canvas.paste(shot, (x, y), mask)
    canvas.save(f"{out}/screenshot-{i}-{name.split('_', 1)[1]}.png")
print("ok")
