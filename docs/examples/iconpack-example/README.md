# bitweather example icon pack

A small valid icon pack in format v1, used to exercise the folder picker,
validator and provider without changing the built-in default pack. It reuses
the default pack's placeholder pixel maps with a distinct mint/pink palette so
an installed example pack is visibly and byte-wise different from the default.

Regenerate it from the repository root with:

```bash
~/tools/bitweather-icons-venv/bin/python scripts/gen_placeholder_icons.py \
    --out-dir docs/examples/iconpack-example \
    --pack-name "bitweather example" --palette example --no-preview
```

Validate it with:

```bash
~/tools/bitweather-icons-venv/bin/python scripts/validate_iconpack.py \
    docs/examples/iconpack-example
```

The PNGs are generated placeholders, not final art; see
[`../../../ICONS.md`](../../../ICONS.md). The pack is licensed under
GPL-3.0-or-later; the licence text is in [`LICENSE`](LICENSE).
