# CodeFlash site

Source of truth for https://flash.deltadev.me/codeflash/ — deployed by copying
this folder to `codeflash/` in the site repo `Flash-Team-1/Cipher-Updates`
(branch `main`, GitHub Pages, custom domain `flash.deltadev.me` via the
`flash` CNAME to `flash-team-1.github.io`). Existing Flash X / Cipher files in
that repo must not be touched.

## Files

- `index.html` — landing (EN primary, Fusha Arabic toggle, light/dark).
- `team/invite/index.html` + `invite.js` — invite landing. Parses the token
  from `/codeflash/team/invite/{token}` or `?token=`, `noindex`, `no-referrer`,
  never logs the token, auto-attempts the app on Android, and previews the
  invite via `POST /rest/v1/rpc/team_invite_preview` on the CodeFlash Supabase
  project (`jbfzbfwrljsmaflkelfv`) with the public publishable key shipped in
  the app. If the RPC is not live yet, a generic card still offers the deep
  links (`codeflash://team/invite/{token}`, `codeflash-beta://…`).
- `plugins/`, `privacy/`, `terms/`, `support/` — concise EN/AR pages.
- `assets/style.css`, `assets/site.js` — shared theme (violet `#8B5CF6`, bolt
  amber `#FFC233`, dark `#0E0E12`, audited from the app) and language/theme
  toggles.
- `codeflash-404-snippet.html` — routing snippet for the site repo root
  `404.html` (see below). Not linked from any page.

## 404 routing (required for invite links)

GitHub Pages serves the repo-root `404.html` for unknown paths, so
`/codeflash/team/invite/{token}` needs that file to route it to the invite
page. Insert the script from `codeflash-404-snippet.html` as the first script
in the root `404.html` `<head>`, before the existing Flash X routing. It only
intercepts `/codeflash/team/invite/{token}` and rewrites it to
`/codeflash/team/invite/?token={token}`; all other paths are untouched.

## Local check

```sh
python3 -m http.server 8000 --directory site
# http://localhost:8000/codeflash/
# http://localhost:8000/codeflash/team/invite/?token=testtoken123
node --check site/codeflash/team/invite/invite.js
node --check site/codeflash/assets/site.js
```
