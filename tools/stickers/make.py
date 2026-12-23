"""Turns the drawings in draw.html into the app's sample packs.

    python make.py path/to/chrome        (any Chromium browser; needs Pillow)

Writes app/src/main/assets: one folder for each pack, and contents.json.
"""
import json
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
ASSETS = HERE.parents[1] / 'app/src/main/assets'
SIDE, FRAME_MS, LIMIT = 512, 60, 500 * 1024

PACKS = [
    ('moods', 'Mochi Moods', 20, [
        ('Laughing', '😂'), ('In love', '😍'), ('Crying', '😭'), ('Angry', '😡'), ('Sleeping', '😴'), ('Winking', '😉'),
        ('Starstruck', '🤩'), ('Shocked', '😱'), ('Being silly', '😜'), ('Speechless', '😑'), ('Royal', '👑'), ('Waving', '👋')]),
    ('critters', 'Critters', 20, [
        ('Cat', '🐱'), ('Dog', '🐶'), ('Bunny', '🐰'), ('Bear', '🐻'), ('Panda', '🐼'), ('Fox', '🦊'), ('Frog', '🐸'),
        ('Penguin', '🐧'), ('Chick', '🐥'), ('Koala', '🐨')]),
    ('vibes', 'Good Vibes', 20, [
        ('Beating heart', '❤️'), ('LOL', '🤣'), ('Thank you', '🙏'), ('Coffee', '☕'), ('Yay!', '🎉'), ('Rocket', '🚀'),
        ('Good morning', '🌅'), ('Star', '⭐'), ('OK!', '👌'), ('Typing', '💬')]),
    ('snacks', 'Snack Time', 1, [
        ('Pizza', '🍕'), ('Burger', '🍔'), ('Donut', '🍩'), ('Ice cream', '🍦'), ('Bubble tea', '🧋'), ('Sushi', '🍣'),
        ('Strawberry', '🍓'), ('Taco', '🌮')]),
]


def photograph(chrome, pack, number, frames):
    columns = min(5, frames)
    width, height = columns * SIDE, -(-frames // columns) * SIDE
    with tempfile.TemporaryDirectory() as folder:
        picture = Path(folder) / 'sheet.png'
        subprocess.run([
            chrome, '--headless', '--allow-file-access-from-files', '--hide-scrollbars', '--virtual-time-budget=6000',
            '--default-background-color=00000000', f'--user-data-dir={folder}/profile', f'--window-size={width},{height}',
            f'--screenshot={picture}', f'{(HERE / "draw.html").as_uri()}?pack={pack}&n={number}',
        ], check=True, capture_output=True, timeout=60)
        with Image.open(picture) as sheet:
            sheet = sheet.convert('RGBA')
            return [sheet.crop((x := i % 5 * SIDE, y := i // 5 * SIDE, x + SIDE, y + SIDE)) for i in range(frames)]


def save(images, target):
    for quality in (90, 80, 70, 55, 40):
        if len(images) == 1:
            images[0].save(target, quality=quality, method=6)
        else:
            images[0].save(target, save_all=True, append_images=images[1:], duration=FRAME_MS, loop=0, quality=quality, method=4)
        if target.stat().st_size <= (LIMIT if len(images) > 1 else 100 * 1024):
            return
    raise SystemExit(f'{target} is too big for WhatsApp')


def main():
    chrome = sys.argv[1]
    packs = []
    for number, (key, name, frames, stickers) in enumerate(PACKS, 1):
        folder = ASSETS / str(number)
        folder.mkdir(parents=True, exist_ok=True)

        def one(i):
            images = photograph(chrome, key, i, frames)
            save(images, folder / f'{i + 1:02}.webp')
            if i == 0:
                images[0].resize((96, 96), Image.LANCZOS).save(folder / 'icon.png', optimize=True)

        with ThreadPoolExecutor(3) as pool:
            list(pool.map(one, range(len(stickers))))
        packs.append({
            'identifier': str(number), 'name': name, 'publisher': 'Peel', 'tray_image_file': 'icon.png',
            'image_data_version': '1', 'avoid_cache': False, 'publisher_email': '', 'publisher_website': '',
            'privacy_policy_website': '', 'license_agreement_website': '', 'animated_sticker_pack': frames > 1,
            'stickers': [{'image_file': f'{i + 1:02}.webp', 'emojis': [emoji], 'accessibility_text': text}
                         for i, (text, emoji) in enumerate(stickers)],
        })
        print(name, len(stickers))
    contents = {'android_play_store_link': '', 'ios_app_store_link': '', 'sticker_packs': packs}
    (ASSETS / 'contents.json').write_text(json.dumps(contents, ensure_ascii=False, indent=1) + '\n', encoding='utf-8')


if __name__ == '__main__':
    main()
