# KLB Android

- Work directly in this repository unless the user requests another workspace.
- Use https://github.com/16yjo/KLB.git as origin and https://github.com/SimoHypers/limusic-android.git as fetch-only upstream.
- After each completed task, commit its changes and push the current branch to origin. Never push to upstream. Preserve existing history, license, and attribution.
- Never commit secrets, API keys, signing keystores, or signing credentials. Keep optional provider credentials outside source control and out of distributed APKs.
- Preserve existing UI and behavior. Use a compatible musicmeta release for accurate music metadata, HD album covers, artist images, synchronized lyrics, and recommendations. If incompatible, integrate suitable providers directly. Use automatic fallback, caching, rate limiting, and Arabic/English matching.
- For Android delivery, build and sign KLB (com.klb.music) with the existing persistent KLB key via limusic.signing in local.properties. Update KLB in place over ADB and launch it. Preserve the separate LiMusic installation and its data. Never uninstall or clear user data.
- Leave testing to the user. Do not run tests or additional reviews unless requested. Fix build and installation blockers and report installation status and blockers concisely.
