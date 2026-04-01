# MuXi Image Tool - Dify Plugin

MuXi text-to-image tool plugin for Dify, powered by Gitee AI sync image generation API.

## Tool

`submit_text_to_image_task(model, prompt, size?, image?, user?, response_format='url', n=1)`

Single-node direct output tool using sync endpoint:
- `POST /images/generations`

Returns:
- `status` (`success` or `failure`)
- `image_url` (top-level single URL, preferred)
- `image_urls` (array, backward-compatible)
- `images_b64` (when `response_format=b64_json`)
- `error_message`
- `raw_output`

## Workflow Usage

Use one Tool node only:
1. Select `submit_text_to_image_task`
2. Set `model` + `prompt` (+ optional params)
3. In downstream nodes, use `image_url` directly

## Credentials

Configure `api_key` in tool provider `muxi_image`.

API key portal:
- https://ai.gitee.com/dashboard/settings/tokens
