# Project instructions

## No vision model

The active model is text-only (no image input support). Sending any image to the
API crashes the session with an `image_url` unsupported-type error.

- Never take screenshots (browser or system) and never attach images to the conversation.
- Never read image files (`.png`, `.jpg`, `.jpeg`, `.gif`, `.webp`, `.bmp`, `.ico`) with the read tool.
- To inspect UI/layout, describe it from code, text output (accessibility tree, DOM, logs) or rendered text files instead.

## Documentation follows the code

The repository carries documents that must always describe the current code:
`README.md`, `SDD.md`, the two coursework reports in `Курсовая/`
(`Пояснительная_записка_полная.docx`, `Пояснительная_записка_короткая.docx`)
and `Листинг_программы.md`.

- When a change is visible from the outside (behaviour, class list, dictionary,
  network training, Word transfer), update `README.md` and the affected `SDD.md`
  sections (architecture, requirements, decisions, tests, weak spots) in the
  same change.
- The reports are generated and are never edited by hand. Fix the texts in
  `Курсовая/content_full.py` / `Курсовая/content_short.py` and rebuild both
  versions with `zcode-python -I Курсовая/build_report.py` (from the repo root;
  it also redraws the figures and rewrites `Листинг_программы.md`; the table of
  contents is built by Word through COM, so Word must be installed).
- If `RuWords`, `DatasetGen`, `NnTagger` or the output for Word changed, re-run
  the measurement probes in `Курсовая/nn_metrics/` and `Курсовая/checks/`
  (commands are in `Курсовая/README.md`), so that the numbers in the reports come
  from fresh runs rather than from stale `.tsv` files.
- Commit the rebuilt `.docx` and `Листинг_программы.md` together with the code:
  the repository must not contain stale generated files.
- `archive/` is the finished state of the previous coursework. Do not modify it.
