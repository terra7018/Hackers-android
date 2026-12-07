# Hackers web

A read-only Hacker News client with six feeds, story links, and threaded
discussions. The browser fetches live data from the official Hacker News
Firebase API. No build step or third-party server dependencies are needed.

From this directory, run:

```sh
PORT=3000 APK_PATH=/home/ubuntu/hackers-app-data/hackers.apk python3 server.py
```

Open http://localhost:3000. Both environment variables are optional; the command
shows their defaults. Keep the Android APK outside this repository; the server
sends it as a download at `/hackers.apk`.
