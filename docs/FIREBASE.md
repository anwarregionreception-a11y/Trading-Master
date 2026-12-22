# Firebase (optional, not wired in this build)

This build stores everything on the phone. To add optional sign-in and cloud sync:
1. Create a Firebase project and add an Android app with id `com.wifiknowledge.app`.
2. Put the downloaded `google-services.json` in `app/` (do not reuse Trading Master's file).
3. Add the Firebase BOM, Auth and Firestore dependencies and the `com.google.gms.google-services` plugin, then write the sign-in screen and sync repository.
4. Publish Firestore rules that allow `users/{uid}/...` only for `request.auth.uid == uid`.
No keys or passwords belong in the repository.
