// Copies the web app into www/ for the Android build; the root files stay as the GitHub Pages site.
const fs = require('fs');
fs.mkdirSync('www', { recursive: true });
for (const f of ['index.html', 'manifest.webmanifest', 'icon-192.png', 'icon-512.png', 'icon-maskable.png', 'apple-touch-icon.png'])
  fs.copyFileSync(f, 'www/' + f);
