"""t0165：双应用 adaptive 启动图标资源与 Manifest 接入契约。

前景 PNG 取样检查：解析 IHDR 尺寸 + 最小 PNG 解码验证四角透明（安全区留白）、
中心不透明，锁定 108dp 画布 / 66dp 安全区口径不回归（无第三方依赖）。
"""
import struct
import unittest
import zlib
from pathlib import Path
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[2]
APPS = {
    "app": ROOT / "src/app/src/main",
    "testapp": ROOT / "src/testapp/src/main",
}
DENSITIES = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
SVG_SOURCES = {
    "app": ROOT / "assets/launcher_icon_sources/app_launcher_icon.svg",
    "testapp": ROOT / "assets/launcher_icon_sources/test_app_launcher_icon.svg",
}
ANDROID_NS = "http://schemas.android.com/apk/res/android"


def png_pixels(path: Path):
    """解码非交错 8-bit RGBA/RGB PNG，返回 (width, height, rows of pixel tuples 含 alpha)。"""
    data = path.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    pos = 8
    idat = b""
    width = height = bit_depth = color_type = None
    while pos < len(data):
        length, kind = struct.unpack(">I4s", data[pos:pos + 8])
        chunk = data[pos + 8:pos + 8 + length]
        if kind == b"IHDR":
            width, height, bit_depth, color_type = struct.unpack(">IIBB", chunk[:10])
            interlace = chunk[12]
            assert interlace == 0, "仅支持非交错 PNG"
        elif kind == b"IDAT":
            idat += chunk
        elif kind == b"IEND":
            break
        pos += 12 + length
    assert bit_depth == 8 and color_type in (6, 2)
    channels = 4 if color_type == 6 else 3
    raw = zlib.decompress(idat)
    stride = width * channels
    rows = []
    prev = bytearray(stride)
    offset = 0
    for _ in range(height):
        filter_type = raw[offset]
        offset += 1
        line = bytearray(raw[offset:offset + stride])
        offset += stride
        for i in range(stride):
            left = line[i - channels] if i >= channels else 0
            up = prev[i]
            up_left = prev[i - channels] if i >= channels else 0
            if filter_type == 0:
                recon = line[i]
            elif filter_type == 1:
                recon = (line[i] + left) & 0xFF
            elif filter_type == 2:
                recon = (line[i] + up) & 0xFF
            elif filter_type == 3:
                recon = (line[i] + ((left + up) >> 1)) & 0xFF
            elif filter_type == 4:
                p = left + up - up_left
                pa, pb, pc = abs(p - left), abs(p - up), abs(p - up_left)
                pred = left if (pa <= pb and pa <= pc) else (up if pb <= pc else up_left)
                recon = (line[i] + pred) & 0xFF
            else:  # pragma: no cover
                raise AssertionError(f"unknown PNG filter {filter_type}")
            line[i] = recon
        rows.append(bytes(line))
        prev = line
    return width, height, channels, rows


def alpha_at(rows, channels, width, x, y):
    row = rows[y]
    if channels == 4:
        return row[x * 4 + 3]
    return 255


class LauncherIconContractTest(unittest.TestCase):
    def test_adaptive_icon_and_manifest_wiring(self):
        for name, res_root in APPS.items():
            with self.subTest(app=name):
                for xml_name in ("ic_launcher.xml", "ic_launcher_round.xml"):
                    xml_path = res_root / "res/mipmap-anydpi-v26" / xml_name
                    self.assertTrue(xml_path.is_file(), xml_path)
                    root = ElementTree.parse(xml_path).getroot()
                    bg = root.find("background")
                    fg = root.find("foreground")
                    self.assertIsNotNone(bg)
                    self.assertIsNotNone(fg)
                    self.assertEqual(
                        "@color/ic_launcher_background",
                        bg.get(f"{{{ANDROID_NS}}}drawable"),
                    )
                    self.assertEqual(
                        "@mipmap/ic_launcher_foreground",
                        fg.get(f"{{{ANDROID_NS}}}drawable"),
                    )
                manifest = (res_root / "AndroidManifest.xml").read_text(encoding="utf-8")
                self.assertIn('android:icon="@mipmap/ic_launcher"', manifest)
                self.assertIn('android:roundIcon="@mipmap/ic_launcher_round"', manifest)
                self.assertTrue(SVG_SOURCES[name].is_file(), SVG_SOURCES[name])

    def test_background_colors(self):
        # t0172 用户裁定：源 SVG 为透明外围+白色圆底，adaptive 背景用白色（原 #0F60E8 蓝底为 t0165 打包自选层，废弃）。
        app_colors = (APPS["app"] / "res/values/ic_launcher_background.xml").read_text(encoding="utf-8")
        self.assertIn("#FFFFFF", app_colors)
        self.assertNotIn("#0F60E8", app_colors)
        # t0174 用户裁定欧宝测试反转为白底（原黑底废弃），与欧宝同为白底、靠内容区分。
        test_colors = (APPS["testapp"] / "res/values/ic_launcher_background.xml").read_text(encoding="utf-8")
        self.assertIn("#FFFFFF", test_colors)
        self.assertNotIn("#FF000000", test_colors)

    def test_foreground_png_densities_and_safe_zone(self):
        for name, res_root in APPS.items():
            for density, size in DENSITIES.items():
                with self.subTest(app=name, density=density):
                    path = res_root / f"res/mipmap-{density}/ic_launcher_foreground.png"
                    self.assertTrue(path.is_file(), path)
                    width, height, channels, rows = png_pixels(path)
                    self.assertEqual((size, size), (width, height))
                    # 四角透明（安全区留白），中央三分之一区域必有不透明像素（主体在安全区内；
                    # testapp 字形中心镂空，不钉单点）
                    for x, y in ((0, 0), (width - 1, 0), (0, height - 1), (width - 1, height - 1)):
                        self.assertEqual(0, alpha_at(rows, channels, width, x, y), (path, x, y))
                    lo, hi = width // 3, 2 * width // 3
                    self.assertTrue(
                        any(
                            alpha_at(rows, channels, width, x, y) == 255
                            for y in range(lo, hi)
                            for x in range(lo, hi)
                        ),
                        (path, "中央区域无不透明像素"),
                    )
                    # 安全区包围盒：alpha>0 像素距中心半径不得越出 66dp 安全区(+1px 抗锯齿容差等价 68dp 直径界)
                    cx = cy = (width - 1) / 2
                    max_r = 0.0
                    for y in range(height):
                        for x in range(width):
                            if alpha_at(rows, channels, width, x, y) > 0:
                                max_r = max(max_r, ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5)
                    self.assertLessEqual(
                        max_r, width * 34 / 108 + 1, (path, f"主体半径 {max_r:.1f}px 越安全区"),
                    )
                    # 前景颜色抽检：主应用左上渐变区蓝分量显著高于红分量；测试应用不透明像素为纯黑（t0174 反转后）
                    def px(x, y):
                        row = rows[y]
                        base = x * channels
                        return row[base], row[base + 1], row[base + 2]
                    if name == "app":
                        r, g, b = px(int(width * 0.35), int(height * 0.30))
                        self.assertGreater(b, r + 20, (path, "左上渐变区应为蓝色调"))
                    else:
                        opaque = [
                            px(x, y)
                            for y in range(lo, hi, 7)
                            for x in range(lo, hi, 7)
                            if alpha_at(rows, channels, width, x, y) == 255
                        ]
                        self.assertTrue(opaque)
                        # t0174 反转后欧宝测试字形为纯黑（原纯白废弃）。
                        self.assertTrue(all(p == (0, 0, 0) for p in opaque), (path, opaque[:3]))


    def test_testapp_glyph_margin_matches_app(self):
        # t0174：欧宝测试字形须缩至与欧宝主体等大（60dp）并留边距，不撑满 66dp 安全区贴边。
        def bbox_dp(res_root, density, size):
            path = res_root / f"res/mipmap-{density}/ic_launcher_foreground.png"
            width, height, channels, rows = png_pixels(path)
            xs = [x for y in range(height) for x in range(width) if alpha_at(rows, channels, width, x, y) > 0]
            ys = [y for y in range(height) for x in range(width) if alpha_at(rows, channels, width, x, y) > 0]
            return (max(xs) - min(xs) + 1) * 108 / width, (max(ys) - min(ys) + 1) * 108 / height

        for density, size in DENSITIES.items():
            with self.subTest(density=density):
                app_w, app_h = bbox_dp(APPS["app"], density, size)
                test_w, test_h = bbox_dp(APPS["testapp"], density, size)
                self.assertLessEqual(abs(test_w - app_w), 2.0)
                self.assertLessEqual(abs(test_h - app_h), 2.0)
                self.assertTrue(59.0 <= test_w <= 61.0, (density, test_w))
                self.assertTrue(59.0 <= test_h <= 61.0, (density, test_h))


if __name__ == "__main__":
    unittest.main()
