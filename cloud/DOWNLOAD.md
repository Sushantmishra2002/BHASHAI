# Public APK distribution

[Download the signed BHSHAI Connect 3.6.2 APK](https://vnbewutmzvillddbehyf.supabase.co/functions/v1/download/BHSHAI-Connect.apk?v=3.6.2)

The public `download` function serves the signed APK. It accepts GET and HEAD for a fixed file, supports byte ranges for interrupted downloads and checks the SHA-256 digest of each part. It has no upload route. The release manifest lives at the top of [index.ts](supabase/functions/download/index.ts).

The original signed APK is available at the link above. A local Android build will differ because the signing key is private. To reproduce the current storage layout in a separate Supabase project, follow these steps.

1. Download the original file. From this directory run `node scripts/prepare-download.mjs path/to/BHSHAI-Connect.apk`. This checks the whole file and writes verified parts under `release-parts/3-6-2/`. Use a fresh output directory for each run.
2. Create a private Storage bucket named `bhshai-releases-v1`. Allow `application/octet-stream` and files up to 3,145,728 bytes. Upload the generated `3-6-2` directory so each object is stored at `3-6-2/<sha256>.bin`. Keep the bucket private.
3. Deploy the `download` function with the configuration in [config.toml](supabase/config.toml). It reads Storage with Supabase server-side credentials. Never copy these into Android or commit them.
4. Download the resulting file anonymously from `/functions/v1/download/BHSHAI-Connect.apk`. Compare its SHA-256 with [the release checksum](checks/SHA256SUMS.txt). A request for bytes 3145600 through 3145864 should return HTTP 206 and 265 bytes spanning two parts.

For a new version, sign the APK, update the manifest and release directory in the function, and generate new parts. Upload them before deploying the updated function. Keep the previous version available until the new download has been verified. Check storage and bandwidth quotas before sharing widely.
