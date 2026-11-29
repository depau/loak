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

# The mark: one filled path of absolute M, L, A and Z commands, in a W x H box.
W, H = 77.2, 60.28
MARK = (
	"M17.64 50.33L35.14 2.25A3.00 3.00 0 0 1 37.40 0.33A18.94 18.94 0 0 1 56.11 7.60"
	"A18.94 18.94 0 0 0 74.83 14.87A2.00 2.00 0 0 1 76.25 18.54A19.14 19.14 0 0 1 55.97 18.41"
	"A19.14 19.14 0 0 0 35.69 18.28L23.28 52.39Z"
	"M0.00 48.28A12.00 12.00 0 1 1 24.00 48.28A12.00 12.00 0 1 1 0.00 48.28Z"
	"M30.38 56.25L41.57 25.51A3.00 3.00 0 0 1 47.21 27.57L37.48 54.28L65.20 54.28L65.20 60.28"
	"L33.20 60.28A3.00 3.00 0 0 1 30.38 56.25Z"
	"M53.20 48.28A12.00 12.00 0 1 1 77.20 48.28A12.00 12.00 0 1 1 53.20 48.28Z"
)

# The Reef theme (Theme.Reef): its primary in the light scheme and in the dark one.
REEF = "#1B6A67"
REEF_DARK = "#9BD0CD"
# the glyph on a Reef tile: Reef's primary container
REEF_LIGHT = "#A8EFEB"
WHITE = "#FFFFFF"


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
	tile = f'<rect x="{inset}" y="{inset}" width="{side}" height="{side}" rx="{radius}" fill="{bg}"/>' if bg else ""
	return (
		'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024">'
		f'{tile}<path d="{fit(1024, frac)}" fill="{fg}"/></svg>'
	)


def png(image: str, px: int) -> bytes:
	return subprocess.run(
		["rsvg-convert", "-w", str(px), "-h", str(px)], input=image.encode(), capture_output=True, check=True
	).stdout


def write(path: str, data: bytes | str) -> None:
	target = ROOT / path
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
	write(f"{res}/drawable/ic_launcher_foreground.xml", vector(108, REEF_LIGHT, fit(108, 0.46)))
	write(f"{res}/drawable/ic_launcher_background.xml", vector(108, REEF, "M0,0h108v108h-108z"))
	write(f"{res}/drawable/ic_loak.xml", vector(24, WHITE, fit(24, 0.92)))
	write(f"{res}/drawable/splash.xml", vector(512, "?android:textColorPrimary", fit(512, 0.4)))
	write(f"{res}/mipmap-xxhdpi/ic_launcher.webp", convert(png(svg(REEF_LIGHT, 0.56, REEF, 40, 150), 144), "webp:-"))
	write(
		f"{res}/mipmap-xxhdpi/ic_launcher_round.webp",
		convert(png(svg(REEF_LIGHT, 0.56, REEF, 24, 488), 144), "webp:-"),
	)

	# the in-app brand icon (Icons.Brand.Loak)
	write("loak/src/commonMain/valkyrieResources/brand/ic_loak.xml", vector(24, WHITE, fit(24, 0.92)))

	# iOS: the layered icon's glyph, and the flat icons of iOS before 26
	write(
		"iosApp/iosApp/AppIcon.icon/Assets/Vector.svg",
		f'<svg width="{W}" height="{H}" viewBox="0 0 {W} {H}" fill="none" xmlns="http://www.w3.org/2000/svg">\n'
		f'<path d="{MARK}" fill="{REEF_LIGHT}"/>\n</svg>\n',
	)
	ios = "iosApp/iosApp/Assets.xcassets/AppIcon.appiconset"
	opaque = ("-alpha", "off", "-define", "png:color-type=2", "png:-")
	write(f"{ios}/light.png", convert(png(svg(REEF_LIGHT, 0.62, REEF), 1024), *opaque))
	write(f"{ios}/dark.png", png(svg(REEF_DARK, 0.62), 1024))
	write(f"{ios}/tinted.png", convert(png(svg(WHITE, 0.62, "#000000"), 1024), *opaque))

	# stores: Play and the sideloading source want the full square
	write("fastlane/metadata/android/en-US/images/icon.png", png(svg(REEF_LIGHT, 0.62, REEF), 256))

	# desktop: a macOS-shaped tile for the window, the Linux launchers and Flatpak
	tile = svg(REEF_LIGHT, 0.5, REEF, 100, 185)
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
			png(svg(REEF_LIGHT, 0.64, REEF, 0, 220), 256),
			"-define", "icon:auto-resize=256,128,64,48,32,16", "ico:-",
		),
	)


if __name__ == "__main__":
	main()
