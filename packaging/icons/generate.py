#!/usr/bin/env python3
"""Rewrites every platform's app icon from the mark and the colors below.

	packaging/icons/generate.py

Needs rsvg-convert (librsvg) and magick (ImageMagick 7). iOS' layered icon
(iosApp/iosApp/AppIcon.icon) gets its glyph from here; its background color and the
glyph's placement are in its icon.json.
"""
import re
import struct
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

# The mark: one filled path of absolute M, L, A and Z commands, in a W x H box. An L leaning
# 20 degrees whose foot ends in a note head, under a beam: stroke 6, head 24, beam 14, 10 between
# beam and head, the beam ending 3 past the head.
W, H = 56.38, 48.0
MARK = (
	"M16.75 1.97A3.00 3.00 0 0 1 19.57 0.00L52.10 0.00A3.00 3.00 0 0 1 54.92 4.03L52.01 12.03"
	"A3.00 3.00 0 0 1 49.19 14.00L18.76 14.00L8.57 42.00L36.29 42.00L36.29 48.00L4.28 48.00"
	"A3.00 3.00 0 0 1 1.47 43.97Z"
	"M24.29 36.00A12.00 12.00 0 1 1 48.29 36.00A12.00 12.00 0 1 1 24.29 36.00Z"
)

# The Life theme in Vibrant (Theme.Life): the tile is its primary; the glyph on it its secondary
# container; the glyph on iOS' own dark tile its primary in the dark scheme.
TILE = "#005CAB"
GLYPH = "#C2D1FF"
GLYPH_DARK = "#79B0FF"
WHITE = "#FFFFFF"
PREVIEW_GLYPH = "#DEE5FF"
STRIPE_LIGHT = "#3A4560"
STRIPE_DARK = "#2B3449"
STRIPES = "url(#stripes)"


def fit(size: float, frac: float) -> str:
	"""The mark's path, `frac` of `size` wide, centred in a size x size canvas."""
	scale = frac * size / W
	tx, ty = (size - W * scale) / 2, (size - H * scale) / 2
	out = []
	for cmd, args in re.findall(r"([MLAZ])([^MLAZ]*)", MARK):
		n = [float(v) for v in args.split()]
		if cmd == "A":
			n = [n[0] * scale, n[1] * scale, *n[2:5], n[5] * scale + tx, n[6] * scale + ty]
		elif n:
			n = [n[0] * scale + tx, n[1] * scale + ty]
		out.append(cmd + " ".join(f"{v:.2f}".rstrip("0").rstrip(".") for v in n))
	return "".join(out)


def svg(fg: str, frac: float, bg: str | None = None, inset: float = 0, radius: float = 0) -> str:
	"""The mark on a 1024 canvas, over a tile inset from its edges with rounded corners."""
	side = 1024 - 2 * inset
	width = side * 0.09 * 2 ** 0.5
	pattern = (
		f'<defs><pattern id="stripes" patternUnits="userSpaceOnUse" width="{width * 2}" height="1024" '
		f'patternTransform="rotate(45)"><rect width="{width * 2}" height="1024" fill="{STRIPE_DARK}"/>'
		f'<rect width="{width}" height="1024" fill="{STRIPE_LIGHT}"/></pattern></defs>'
	) if bg == STRIPES else ""
	tile = f'<rect x="{inset}" y="{inset}" width="{side}" height="{side}" rx="{radius}" fill="{bg}"/>' if bg else ""
	mark = f'<path d="{fit(1024, frac)}" fill="{fg}"/>' if frac else ""
	return (
		'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024">'
		f'{pattern}{tile}{mark}</svg>'
	)


def png(image: str, px: int) -> bytes:
	return subprocess.run(
		["rsvg-convert", "-w", str(px), "-h", str(px)], input=image.encode(), capture_output=True, check=True
	).stdout


def write(path: str, data: bytes | str) -> None:
	target = ROOT / path
	target.parent.mkdir(parents=True, exist_ok=True)
	target.write_bytes(data.encode() if isinstance(data, str) else data)
	print(path)


def convert(data: bytes, *args: str) -> bytes:
	return subprocess.run(["magick", "png:-", *args], input=data, capture_output=True, check=True).stdout


def vector(viewport: int, color: str, path: str) -> str:
	return f"""<?xml version="1.0" encoding="utf-8"?>
<!-- Written by packaging/icons/generate.py -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
	android:width="{viewport}dp"
	android:height="{viewport}dp"
	android:viewportWidth="{viewport}"
	android:viewportHeight="{viewport}">
	<path
		android:fillColor="{color}"
		android:pathData="{path}" />
</vector>
"""


def main() -> None:
	# Android: adaptive icon (the foreground is also the themed icon), status bar and car
	# icon, splash screen, and the raster launcher icons of Android 7
	res = "loakApp/src/main/res"
	write(f"{res}/drawable/ic_launcher_foreground.xml", vector(108, GLYPH, fit(108, 0.4)))
	write(f"{res}/drawable/ic_launcher_background.xml", vector(108, TILE, "M0,0h108v108h-108z"))
	write(f"{res}/drawable/ic_loak.xml", vector(24, WHITE, fit(24, 0.84)))
	write(f"{res}/drawable/splash.xml", vector(512, "?android:textColorPrimary", fit(512, 0.35)))
	write(f"{res}/mipmap-xxhdpi/ic_launcher.webp", convert(png(svg(GLYPH, 0.49, TILE, 40, 150), 144), "webp:-"))
	write(
		f"{res}/mipmap-xxhdpi/ic_launcher_round.webp",
		convert(png(svg(GLYPH, 0.49, TILE, 24, 488), 144), "webp:-"),
	)


	# Pre-release launchers share a separate foreground; themed icons keep the original mask.
	write(f"{res}/drawable/ic_launcher_preview_foreground.xml", vector(108, PREVIEW_GLYPH, fit(108, 0.4)))
	write(f"{res}/drawable-nodpi/ic_launcher_preview_background.png", png(svg(WHITE, 0, STRIPES), 432))
	adaptive = (
		'<?xml version="1.0" encoding="utf-8"?>\n'
		'<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
		'\t<background android:drawable="@drawable/ic_launcher_preview_background" />\n'
		'\t<foreground android:drawable="@drawable/ic_launcher_preview_foreground" />\n'
		'\t<monochrome android:drawable="@drawable/ic_launcher_foreground" />\n'
		'</adaptive-icon>\n'
	)
	for name, inset, radius in (("ic_launcher_preview", 40, 150), ("ic_launcher_preview_round", 24, 488)):
		write(f"{res}/mipmap-anydpi-v26/{name}.xml", adaptive)
		write(f"{res}/mipmap-xxhdpi/{name}.webp", convert(png(svg(PREVIEW_GLYPH, 0.49, STRIPES, inset, radius), 144), "webp:-"))
	# the in-app brand icon (Icons.Brand.Loak)
	write("loak/src/commonMain/valkyrieResources/brand/ic_loak.xml", vector(24, WHITE, fit(24, 0.84)))

	# iOS: the layered icon's glyph, and the flat icons of iOS before 26
	write(
		"iosApp/iosApp/AppIcon.icon/Assets/Vector.svg",
		f'<svg width="{W}" height="{H}" viewBox="0 0 {W} {H}" fill="none" xmlns="http://www.w3.org/2000/svg">\n'
		f'<path d="{MARK}" fill="{GLYPH}"/>\n</svg>\n',
	)
	ios = "iosApp/iosApp/Assets.xcassets/AppIcon.appiconset"
	opaque = ("-alpha", "off", "-define", "png:color-type=2", "png:-")
	write(f"{ios}/light.png", convert(png(svg(GLYPH, 0.55, TILE), 1024), *opaque))
	write(f"{ios}/dark.png", png(svg(GLYPH_DARK, 0.55), 1024))
	write(f"{ios}/tinted.png", convert(png(svg(WHITE, 0.55, "#000000"), 1024), *opaque))

	# stores: Play and the sideloading source want the full square
	write("fastlane/metadata/android/en-US/images/icon.png", png(svg(GLYPH, 0.55, TILE), 256))


	# The preview icon uses a separate flat catalog entry; dark/tinted artwork is unchanged.
	preview_ios = "iosApp/iosApp/Assets.xcassets/AppIconPreview.appiconset"
	write(f"{preview_ios}/Contents.json", (ROOT / ios / "Contents.json").read_bytes())
	write(f"{preview_ios}/light.png", convert(png(svg(PREVIEW_GLYPH, 0.55, STRIPES), 1024), *opaque))
	write(f"{preview_ios}/dark.png", png(svg(GLYPH_DARK, 0.55), 1024))
	write(f"{preview_ios}/tinted.png", convert(png(svg(WHITE, 0.55, "#000000"), 1024), *opaque))
	# desktop: a macOS-shaped tile for the window, the Linux launchers and Flatpak
	tile = svg(GLYPH, 0.44, TILE, 100, 185)
	for path, px in (
		("loakDesktop/icons/loak.png", 256),
		("loakDesktop/src/desktopMain/resources/icons/loak.png", 256),
		("packaging/flatpak/icons/64x64.png", 64),
		("packaging/flatpak/icons/128x128.png", 128),
	):
		write(path, png(tile, px))
	icns = b"".join(
		kind + struct.pack(">I", len(data) + 8) + data
		for kind, px in (
			(b"ic07", 128), (b"ic08", 256), (b"ic09", 512), (b"ic10", 1024),
			(b"ic11", 32), (b"ic12", 64), (b"ic13", 256), (b"ic14", 512),
		)
		for data in [png(tile, px)]
	)
	write("loakDesktop/icons/macos/AppIcon.icns", b"icns" + struct.pack(">I", len(icns) + 8) + icns)
	# Windows draws the icon edge to edge
	write(
		"loakDesktop/icons/loak.ico",
		convert(
			png(svg(GLYPH, 0.56, TILE, 0, 220), 256),
			"-define", "icon:auto-resize=256,128,64,48,32,16", "ico:-",
		),
	)

	preview_tile = svg(PREVIEW_GLYPH, 0.44, STRIPES, 100, 185)
	for path, px in (
		("loakDesktop/icons/loak-preview.png", 256),
		("loakDesktop/src/desktopMain/resources/icons/loak-preview.png", 256),
		("packaging/flatpak/icons/64x64-preview.png", 64),
		("packaging/flatpak/icons/128x128-preview.png", 128),
	):
		write(path, png(preview_tile, px))
	preview_icns = b"".join(
		kind + struct.pack(">I", len(data) + 8) + data
		for kind, px in (
			(b"ic07", 128), (b"ic08", 256), (b"ic09", 512), (b"ic10", 1024),
			(b"ic11", 32), (b"ic12", 64), (b"ic13", 256), (b"ic14", 512),
		)
		for data in [png(preview_tile, px)]
	)
	write("loakDesktop/icons/macos/AppIconPreview.icns", b"icns" + struct.pack(">I", len(preview_icns) + 8) + preview_icns)
	write(
		"loakDesktop/icons/loak-preview.ico",
		convert(
			png(svg(PREVIEW_GLYPH, 0.56, STRIPES, 0, 220), 256),
			"-define", "icon:auto-resize=256,128,64,48,32,16", "ico:-",
		),
	)


if __name__ == "__main__":
	main()
