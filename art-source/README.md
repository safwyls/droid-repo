# Part art source

`droidparts.svg` is Sam's parts sheet (drawn in Affinity) and `tow-and-crate.svg` the tow cable. The app's
bundled drawings in `app/src/main/assets/part-art` are cut from them:

```
pip install svgelements pillow   # rsvg-convert is needed too
python3 extract.py               # one raw SVG per piece, into raw/
python3 build_pack.py            # recolour classes and mount rects, into pack/
cp pack/*.svg ../app/src/main/assets/part-art/
python3 assemble.py              # optional: preview a few assembled droids as assembled.png
```

`pack/side/` gets the side views (R leg, R center leg, C leg, C wheel, A-LT leg) and the straight Chopper arm,
which the front view doesn't use yet.
