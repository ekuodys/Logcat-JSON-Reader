# Changelog

## v0.4.0
- Calls without a body (e.g. `GET`, `204` responses) are now listed too, as `{}` with their HTTP headers, labelled with the endpoint.

## v0.3.0
- **Noise filter:** empty `{}` / `[]` and single-scalar arrays such as `[ 12345 ]` are no longer listed.
- **Auto-start:** capture starts at IDE startup for every connected device, even if the tool window is not open. Toolbar: Pause / Resume (all devices).
- **Per-device logs:** captures are stored by device serial. The device dropdown offers *All devices* plus every device seen this session (disconnected ones stay, labelled). Clear removes only the selected device's items.
- **Headers:** the preview shows the request/response HTTP headers (OkHttp logging) above the body. Header text is searchable. Copy JSON copies the body only.
- **New devices:** connecting a device switches the view to it; other devices' logs are kept and remain selectable.
- Capped at 20,000 items (oldest dropped). Logs are in memory only, per IDE session.

## v0.2.0
Device and application filters, endpoint labels, whole-list JSON assembly.

## v0.1.0
Initial MVP.
