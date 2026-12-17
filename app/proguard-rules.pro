# SquadChat uses no reflection-based libraries, so the default optimized rules are enough.
# Keep the overlay service entry point referenced from the manifest.
-keep class com.squadchat.app.overlay.OverlayService { *; }
