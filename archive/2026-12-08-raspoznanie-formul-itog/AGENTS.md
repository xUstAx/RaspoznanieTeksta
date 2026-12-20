# Project instructions

## No vision model

The active model is text-only (no image input support). Sending any image to the
API crashes the session with an `image_url` unsupported-type error.

- Never take screenshots (browser or system) and never attach images to the conversation.
- Never read image files (`.png`, `.jpg`, `.jpeg`, `.gif`, `.webp`, `.bmp`, `.ico`) with the read tool.
- To inspect UI/layout, describe it from code, text output (accessibility tree, DOM, logs) or rendered text files instead.
