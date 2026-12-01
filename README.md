# Workout routine (installable web app)

Static files only: no build step, no server code.

## Put it online (any static https host)
- GitHub Pages: new repo → upload these files to the root → Settings → Pages → Deploy from branch `main` / root.
- Netlify: drag this folder onto https://app.netlify.com/drop

## Install on Android
Open the URL in Chrome → tap "Install app" in the header (or Chrome menu → Install app).

## Data
Everything is stored on the phone (localStorage). Use History → Export backup now and then.
To ship an update, bump `CACHE` in sw.js so phones pick up the new files.
