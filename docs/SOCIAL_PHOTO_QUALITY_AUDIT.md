# LunaAndroid social photo quality and download performance

**Implementation handoff for Claude · 2026-11-30**

Luna can select a smaller social photo even when the same extraction flow already has a larger rendition. Fix candidate selection before changing the transfer engine. The quality target is the highest-resolution uncropped rendition the platform exposes to the current session. Platforms can serve files that differ from the original upload.

The audit used the working tree on `main` at base commit `705f412`, including local changes. Terra 6.1 scanned Luna. Sol checked upstream code and maintainer guidance. Verify the current branch, working-tree changes, and referenced functions before editing.

## Findings and implementation order

### 1. Rank photos by reliable dimensions

- **Confirmed in a JVM test.** The WebView scorer ranked an API candidate at 320 × 320 above a DOM candidate at 1080 × 1350 for the same canonical photo. The API bonus outweighs the pixel count. A missing dimension can also become an assumed 4096-pixel width. [Sniffer score and canonical key](../app/src/main/java/com/luna/android/ui/components/SnifferModels.kt#L88) · [Candidate merge](../app/src/main/java/com/luna/android/ui/components/WebViewSnifferDialog.kt#L131)
- **Confirmed in a JVM test.** The structured Instagram parser selected a URL with no size metadata over an available 1080 × 1350 photo. A non-cropped candidate with unknown width receives `Int.MAX_VALUE`. [Instagram candidate selection](../app/src/main/java/com/luna/android/extractor/Tier1SocialExtractor.kt#L284)
- **Fix.** Group variants by photo. Prefer uncropped candidates with verified dimensions and use source priority to break ties. Treat unknown size as unknown. Keep the winning URL and its metadata together. Preserve carousel order and the existing video selection behavior.

### 2. Use previews only when necessary

- **Confirmed in source.** Instagram stops at the first nonempty extraction result. Embed and Open Graph results can supply a preview with unknown dimensions. In WebView, `bestSrc()` can select a `srcset` URL while the reported dimensions still describe the loaded `currentSrc`. [Instagram fallback order](../app/src/main/java/com/luna/android/extractor/Tier1SocialExtractor.kt#L88) · [Open Graph parsing](../app/src/main/java/com/luna/android/extractor/Tier1SocialExtractor.kt#L1489) · [WebView source selection](../app/src/main/java/com/luna/android/ui/components/SnifferScanScript.kt#L43)
- **Fix.** Rank variants from metadata already in the response. Use dimensions that belong to the selected URL. A `srcset` width descriptor can establish width. Use the loaded image dimensions only when they belong to that URL. Keep the existing fast path for a complete result with reliable dimensions. Bound extra lookups to cases with evidence of a crop, a preview, missing slides, or a material size shortfall. Preserve signed CDN URLs.
- **Platform behavior.** X already requests `name=orig`. If the original rendition is unavailable, try a documented fallback. Retry the same rendition on transient errors. TikTok currently picks the first usable signed URL per slide. A list can contain alternate CDN hosts for the same rendition. Rank TikTok variants only when metadata identifies an actual size difference. [X normalization](../app/src/main/java/com/luna/android/extractor/Tier1SocialExtractor.kt#L1478) · [TikTok photo extraction](../app/src/main/java/com/luna/android/extractor/Tier1SocialExtractor.kt#L1043)

### 3. Preserve photo bytes and use the actual format

- **Confirmed in a JVM test.** The WebView filename generator labels a WebP URL as `.png` when PNG is selected. The processor uses the extension to decide whether it can skip conversion. This can leave WebP bytes under a PNG filename. The test exercised the filename generator. The processor behavior was traced in source. [WebView filename generator](../app/src/main/java/com/luna/android/ui/components/SnifferModels.kt#L49) · [Photo processor](../app/src/main/java/com/luna/android/storage/MediaPostProcessor.kt#L34)
- **Confirmed in source.** JPG conversion uses quality 95. The conversion code does not explicitly resize the bitmap. It still re-encodes the image and requires a full decode. [Photo decode and encode](../app/src/main/java/com/luna/android/storage/MediaPostProcessor.kt#L53)
- **Fix.** Provide a source-preserving path that streams the selected rendition and retains its bytes. Use the actual image format for the filename and published MIME type. Make JPG or PNG conversion explicit. Check compatibility with existing saved preferences before choosing a default or migration.

## Performance and acceptance checks

Keep the direct-download path for small files. Luna already uses one segment for known payloads smaller than 2 MiB. Use a separate, small preview URL where the platform supplies one. Acquire the full photo once on the normal download path. Keep candidate selection independent of HTTP probing for every URL. [Segment planner](../app/src/main/java/com/luna/android/engine/SegmentPlanner.kt#L6) · [Photo preview assignment](../app/src/main/java/com/luna/android/extractor/Tier1SocialExtractor.kt#L552) · [Preview fetch and subsampling](../app/src/main/java/com/luna/android/ui/components/SnifferThumbnail.kt#L45)

| Check | Expected result |
| --- | --- |
| Instagram structured candidates | A candidate with unknown size cannot win by receiving an invented maximum width. |
| WebView variants | A 1080 × 1350 non-cropped photo wins over a 320 × 320 candidate for the same photo regardless of source. |
| Instagram carousel and fallback | Keep all available slides in order. Preserve mixed photo and video behavior. Identify cases where the only available photo is a preview. |
| X and TikTok | Verify X original and unavailable-original cases. Verify that alternate TikTok CDN URLs do not reorder or duplicate slides. |
| File fidelity | Compare SHA-256 against the selected CDN response in source-preserving mode. Check actual dimensions, file format, and published MIME type. Ensure explicit conversion preserves pixel dimensions. |
| Performance | Run baseline and candidate builds on the same device and network with identical fixture payloads. Record request count, extraction time, time to first byte, transfer throughput, and time until the file is available. Record the payload size separately when comparing different resolutions. |

Add focused regression tests for the three reproduced cases. Use recorded or synthetic candidate data and a local HTTP fixture for repeatable tests. Then verify controlled public posts on a device for Instagram, X, and TikTok. Include the paste, share, and Media Browser paths where they are available.

## Upstream references

- Sealplus at `5fb3f0d541ed62369bf643d969442b458c8534be` preserves JPEG bytes in its original-quality YouTube thumbnail path. It scopes aria2c to direct transfer protocols. [Thumbnail source](https://github.com/MaheshTechnicals/Sealplus/blob/5fb3f0d541ed62369bf643d969442b458c8534be/app/src/main/java/com/junkfood/seal/util/ThumbnailUtil.kt#L113-L130) · [Transfer source](https://github.com/MaheshTechnicals/Sealplus/blob/5fb3f0d541ed62369bf643d969442b458c8534be/app/src/main/java/com/junkfood/seal/util/DownloadUtil.kt#L803-L831)
- gallery-dl checks available Instagram dimensions against source metadata and warns about materially smaller results. Its X maintainer documents ordered fallback for unavailable variants and retries for transient failures. Its TikTok extractor uses the first signed URL and reads the slide dimensions separately. [Instagram source](https://github.com/mikf/gallery-dl/blob/master/gallery_dl/extractor/instagram.py#L239-L301) · [X maintainer discussion](https://github.com/mikf/gallery-dl/discussions/5034) · [TikTok source](https://github.com/mikf/gallery-dl/blob/master/gallery_dl/extractor/tiktok.py#L76-L93)

## Verification completed during the audit

- **50 tests passed** in the existing extractor and engine JVM suites for `sideloadDebug`. The run used an isolated source copy and `:app:testSideloadDebugUnitTest` with filters for `com.luna.android.extractor.*` and `com.luna.android.engine.*`.
- **3 temporary observation tests passed** in the isolated copy. They reproduced the current candidate and filename behavior. Their assertions describe the audited behavior. Invert the relevant assertions when adding regression tests for the fixes.
- **Pending.** Device and live CDN checks, Play flavor validation, and before-and-after performance measurements. Sealplus was compared at source level because the REA Android provider reported that its JADX dependency was missing.
