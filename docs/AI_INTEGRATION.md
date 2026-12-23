# AI text-to-3D integration

The Android client will use a provider abstraction so the app is not locked to one text-to-3D service.

Expected flow:
1. User enters a text prompt and optional style/quality settings.
2. App submits the job to a configured HTTPS backend/provider.
3. Backend returns job status and a downloadable model asset.
4. App validates the asset, previews it, and imports it into the scene.
5. User exports the final asset as GLB/glTF for Godot.

Security:
- Do not embed private provider API keys in the Android APK.
- Keep provider secrets on a backend.
- Validate file type, file size, and download origin.
- Make online generation explicitly opt-in.

Offline mode:
- Manual modeling and local editing should remain usable without network access.
- AI generation is online-only until a suitable on-device model is selected and benchmarked.
