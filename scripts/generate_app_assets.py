# -*- coding: utf-8 -*-
"""生成 Android 应用图标与启动屏（Pillow 绘制，无外部素材）

输出：
- mobile/resources/icon.png (1024x1024)
- mobile/resources/splash.png (2732x2732)
- 直接写入 android 工程的 mipmap-* / drawable-* 目录（若已存在 cap add android 生成的结构）
"""
import math
import os
import random

from PIL import Image, ImageDraw, ImageFilter, ImageFont

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES_DIR = os.path.join(BASE, "mobile", "resources")
ANDROID_RES = os.path.join(BASE, "frontend", "android", "app", "src", "main", "res")

FONT_PATH = r"C:\Windows\Fonts\msyh.ttc"
FONT_BOLD = r"C:\Windows\Fonts\msyhbd.ttc"


def lerp(c1, c2, t):
    return tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(3))


def radial_orb(size, center, radius, inner, mid, outer):
    """绘制实心星球：内部渐变 + 边缘暗部，保持不透明边缘"""
    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(layer)
    steps = 90
    for i in range(steps, 0, -1):
        t = i / steps
        r = max(1, int(radius * t))
        if t > 0.62:
            color = lerp(mid, outer, (t - 0.62) / 0.38)
        else:
            color = lerp(inner, mid, t / 0.62)
        draw.ellipse(
            [center[0] - r, center[1] - r, center[0] + r, center[1] + r],
            fill=color + (255,),
        )
    return layer


def draw_ring(layer, center, rx, ry, angle, color, width):
    ring = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    draw = ImageDraw.Draw(ring)
    box = [center[0] - rx, center[1] - ry, center[0] + rx, center[1] + ry]
    draw.ellipse(box, outline=color, width=width)
    ring = ring.rotate(angle, resample=Image.BICUBIC, center=center)
    layer.alpha_composite(ring)


def make_icon(size=1024, with_bg=True):
    scale = 2
    W = size * scale
    img = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    if with_bg:
        bg = Image.new("RGBA", (W, W), (5, 6, 13, 255))
        glow = Image.new("RGBA", (W, W), (0, 0, 0, 0))
        gd = ImageDraw.Draw(glow)
        gd.ellipse([W * 0.05, W * 0.02, W * 0.95, W * 0.92], fill=(30, 58, 95, 120))
        glow = glow.filter(ImageFilter.GaussianBlur(W * 0.12))
        bg.alpha_composite(glow)
        img = bg

    rnd = random.Random(20261021)
    stars = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    sd = ImageDraw.Draw(stars)
    for _ in range(70):
        x = rnd.uniform(W * 0.05, W * 0.95)
        y = rnd.uniform(W * 0.05, W * 0.95)
        r = rnd.uniform(W * 0.0012, W * 0.0032)
        a = int(rnd.uniform(70, 210))
        sd.ellipse([x - r, y - r, x + r, y + r], fill=(255, 255, 255, a))
    img.alpha_composite(stars)

    cx, cy = W * 0.5, W * 0.47
    radius = W * 0.255
    halo = radial_orb(W, (cx, cy), radius * 1.9, (110, 180, 255, 120), (80, 70, 170, 60), (10, 12, 26, 0))
    halo = halo.filter(ImageFilter.GaussianBlur(W * 0.05))
    img.alpha_composite(halo)

    orb = radial_orb(W, (cx * 0.985, cy * 0.975), radius, (206, 244, 255, 255), (96, 150, 240, 255), (16, 26, 62, 255))
    img.alpha_composite(orb)

    # 左上高光
    shine = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    shine_d = ImageDraw.Draw(shine)
    shine_d.ellipse(
        [cx - radius * 0.62, cy - radius * 0.72, cx - radius * 0.08, cy - radius * 0.18],
        fill=(235, 250, 255, 70),
    )
    shine = shine.filter(ImageFilter.GaussianBlur(W * 0.018))
    img.alpha_composite(shine)

    # 轨道环
    ring_layer = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    draw_ring(ring_layer, (cx, cy), radius * 1.66, radius * 0.5, -20, (176, 226, 255, 190), max(2, int(W * 0.0048)))
    draw_ring(ring_layer, (cx, cy), radius * 1.4, radius * 0.42, 30, (192, 176, 255, 110), max(2, int(W * 0.0032)))
    img.alpha_composite(ring_layer)

    return img.resize((size, size), Image.LANCZOS)


def make_round_icon(size=1024):
    icon = make_icon(size, with_bg=True)
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, size, size], fill=255)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    out.paste(icon, (0, 0), mask)
    return out


def make_foreground(size=1024):
    """自适应图标前景：透明背景，内容缩到中间 66% 安全区"""
    icon = make_icon(size, with_bg=False)
    return icon


def make_splash(size=2732):
    scale = 1
    W = size * scale
    img = Image.new("RGBA", (W, W), (5, 6, 13, 255))

    glow = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse([W * 0.18, W * 0.10, W * 0.82, W * 0.74], fill=(38, 70, 120, 130))
    glow = glow.filter(ImageFilter.GaussianBlur(W * 0.08))
    img.alpha_composite(glow)

    rnd = random.Random(777)
    sd = ImageDraw.Draw(img)
    for _ in range(220):
        x = rnd.uniform(0, W)
        y = rnd.uniform(0, W)
        r = rnd.uniform(W * 0.0006, W * 0.0016)
        a = int(rnd.uniform(40, 180))
        sd.ellipse([x - r, y - r, x + r, y + r], fill=(255, 255, 255, a))

    logo_size = int(W * 0.30)
    logo = make_icon(logo_size, with_bg=False)
    img.alpha_composite(logo, ((W - logo_size) // 2, int(W * 0.30)))

    draw = ImageDraw.Draw(img)
    try:
        title_font = ImageFont.truetype(FONT_BOLD, int(W * 0.062))
        en_font = ImageFont.truetype(FONT_PATH, int(W * 0.018))
        sub_font = ImageFont.truetype(FONT_PATH, int(W * 0.022))
    except OSError:
        title_font = en_font = sub_font = ImageFont.load_default()

    title = "幻乐"
    tb = draw.textbbox((0, 0), title, font=title_font)
    draw.text(((W - (tb[2] - tb[0])) / 2, W * 0.635), title, font=title_font, fill=(240, 245, 255, 255))

    en = "F A N T A S Y   M U S I C"
    eb = draw.textbbox((0, 0), en, font=en_font)
    draw.text(((W - (eb[2] - eb[0])) / 2, W * 0.725), en, font=en_font, fill=(150, 168, 205, 255))

    sub = "在星海里，听见整个宇宙的声音"
    sb = draw.textbbox((0, 0), sub, font=sub_font)
    draw.text(((W - (sb[2] - sb[0])) / 2, W * 0.775), sub, font=sub_font, fill=(120, 134, 168, 255))

    return img.resize((size, size), Image.LANCZOS)


def save_density_icons(icon, round_icon, foreground):
    densities = {
        "mipmap-mdpi": 48,
        "mipmap-hdpi": 72,
        "mipmap-xhdpi": 96,
        "mipmap-xxhdpi": 144,
        "mipmap-xxxhdpi": 192,
    }
    foreground_ratio = {"mipmap-mdpi": 108, "mipmap-hdpi": 162, "mipmap-xhdpi": 216,
                        "mipmap-xxhdpi": 324, "mipmap-xxxhdpi": 432}
    for folder, px in densities.items():
        target = os.path.join(ANDROID_RES, folder)
        if not os.path.isdir(target):
            continue
        icon.resize((px, px), Image.LANCZOS).save(os.path.join(target, "ic_launcher.png"))
        round_icon.resize((px, px), Image.LANCZOS).save(os.path.join(target, "ic_launcher_round.png"))
        fg_px = foreground_ratio[folder]
        foreground.resize((fg_px, fg_px), Image.LANCZOS).save(os.path.join(target, "ic_launcher_foreground.png"))
        print("  写入", folder)


def make_splash_logo(size=1024):
    """启动页 logo：透明背景的星球 + 光环 + 柔和光晕（无底图，可叠加在任意深色背景上）"""
    W = size * 2
    img = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    cx, cy = W * 0.5, W * 0.47
    radius = W * 0.255

    # 柔和光晕：由外向内叠加低透明度圆，边缘自然淡出到透明
    glow = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    layers = 48
    for i in range(layers, 0, -1):
        t = i / layers
        r = radius * (1.0 + t)
        alpha = int(90 * (1.0 - t) ** 2)
        gd.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(96, 148, 240, alpha))
    glow = glow.filter(ImageFilter.GaussianBlur(W * 0.045))
    img.alpha_composite(glow)

    orb = radial_orb(W, (cx, cy), radius, (206, 244, 255, 255), (96, 150, 240, 255), (16, 26, 62, 255))
    img.alpha_composite(orb)

    shine = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    shine_draw = ImageDraw.Draw(shine)
    shine_draw.ellipse(
        [cx - radius * 0.62, cy - radius * 0.72, cx - radius * 0.08, cy - radius * 0.18],
        fill=(235, 250, 255, 70),
    )
    shine = shine.filter(ImageFilter.GaussianBlur(W * 0.018))
    img.alpha_composite(shine)

    rings = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    draw_ring(rings, (cx, cy), radius * 1.66, radius * 0.5, -20, (176, 226, 255, 190), max(2, int(W * 0.0048)))
    draw_ring(rings, (cx, cy), radius * 1.4, radius * 0.42, 30, (192, 176, 255, 110), max(2, int(W * 0.0032)))
    img.alpha_composite(rings)

    return img.resize((size, size), Image.LANCZOS)


def make_splash_mark(width=1200, height=1450):
    """启动页标识：星球 + 幻乐 + FANTASY MUSIC + 标语（透明底，固定尺寸，不随屏幕比例拉伸）"""
    img = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    logo_size = int(width * 0.80)
    logo = make_splash_logo(logo_size)
    img.alpha_composite(logo, ((width - logo_size) // 2, int(height * 0.01)))

    draw = ImageDraw.Draw(img)
    try:
        title_font = ImageFont.truetype(FONT_BOLD, int(width * 0.14))
        en_font = ImageFont.truetype(FONT_PATH, int(width * 0.034))
        sub_font = ImageFont.truetype(FONT_PATH, int(width * 0.039))
    except OSError:
        title_font = en_font = sub_font = ImageFont.load_default()

    draw.text((width / 2, height * 0.685), "幻乐", font=title_font,
              fill=(240, 245, 255, 255), anchor="ma")
    draw.text((width / 2, height * 0.848), "F A N T A S Y   M U S I C", font=en_font,
              fill=(150, 168, 205, 255), anchor="ma")
    draw.text((width / 2, height * 0.895), "在星海里，听见整个宇宙的声音", font=sub_font,
              fill=(130, 144, 178, 255), anchor="ma")
    return img


def save_splash_assets():
    """写入启动页素材：drawable-nodpi/splash_mark.png（固定尺寸，居中显示）

    历史版本曾把 2732x2732 整屏图作为 android:windowBackground，
    Android 会按窗口比例拉伸（圆形星球变竖椭圆），这里改为小尺寸居中标识。
    """
    mark = make_splash_mark(1200, 1450)
    mark.save(os.path.join(RES_DIR, "splash-mark.png"))
    if not os.path.isdir(ANDROID_RES):
        print("未找到 android 工程，跳过启动页资源写入")
        return
    target = os.path.join(ANDROID_RES, "drawable-nodpi")
    os.makedirs(target, exist_ok=True)
    mark.save(os.path.join(target, "splash_mark.png"))
    stale = os.path.join(ANDROID_RES, "drawable", "splash.png")
    if os.path.isfile(stale):
        os.remove(stale)
    print("  写入 drawable-nodpi/splash_mark.png，清理旧 drawable/splash.png")


def main():
    os.makedirs(RES_DIR, exist_ok=True)
    print("生成应用图标 ...")
    icon = make_icon(1024, with_bg=True)
    round_icon = make_round_icon(1024)
    foreground = make_foreground(1024)
    icon.save(os.path.join(RES_DIR, "icon.png"))
    icon.save(os.path.join(RES_DIR, "icon-only.png"))
    round_icon.save(os.path.join(RES_DIR, "icon-round.png"))
    foreground.save(os.path.join(RES_DIR, "icon-foreground.png"))

    print("生成启动屏 ...")
    splash = make_splash(2732)
    splash.save(os.path.join(RES_DIR, "splash.png"))
    splash.save(os.path.join(RES_DIR, "splash-dark.png"))

    if os.path.isdir(ANDROID_RES):
        print("写入 Android 工程资源 ...")
        save_density_icons(icon, round_icon, foreground)
        save_splash_assets()
    else:
        print("未找到 android 工程，跳过资源写入（先执行 npx cap add android）")
    print("完成")


if __name__ == "__main__":
    main()
