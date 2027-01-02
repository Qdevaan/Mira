# What Mira knows, and who it talks to

Mira has no server of its own. It has no ads, no accounts and no tracking, and it counts nothing. What it remembers (where you stopped,
your settings, favourites and collections) stays in the app's own folder on your phone. It leaves it only in a backup file that you make, or with
Android's own backup to your Google account, if you turned that on for your phone.

The pictures of your videos that Mira shows in its lists lie in its cache on the phone, and in no backup. Of a video from a link it is what
was on the screen when you last stopped it, and it goes when you remove the link. Of private videos, none is ever written down.

## Connections

Mira only opens these, and only for the reason next to them.

| To | When | What is sent |
|---|---|---|
| `api.github.com`, and GitHub's file server | When you open the app, at most once an hour, to see if there is a new version. Can be turned off under Updates | Nothing about you or your videos |
| `api.tvmaze.com`, `static.tvmaze.com` | Only if you turn on posters | The names of shows on the main pages |
| `en.wikipedia.org`, `upload.wikimedia.org` | Only if you turn on posters | The names of films on the main pages |
| `api.opensubtitles.com` | Only when you look for subtitles there | The title and a checksum of that video, the language, and your own key |
| `huggingface.co`, and its file servers | The first time you want subtitles written from the speech, once for each of the two models | Nothing about you or your videos. The listening happens on your phone |
| Pages you open under "Downloads", such as `x.com` | Only while the page is open in Mira | What any browser sends. If you sign in, that is between you and the page. Mira only looks where the page's videos come from, and which files it links to. Sign-ins stay on the phone, are left out of backups, and can be forgotten under Settings, Downloads |
| Addresses you enter or share with Mira | When you play or download something from there, and before, to see what it is and how large | What every download sends |
| Everything in your own network | When you open "Play on a TV" | The question which TVs are there. The one you choose gets that video and its title |
| PCs in your own network | When you open "Videos on your PC" | The name and password you entered for that PC. They are kept encrypted |
| Whoever has the code when you watch together | Until you stop it, and only in your own network | The video you are watching, and where you are in it |
| Whoever has the code of a video you send | While the page with the code is open, and only in your own network | That one video |

As with every connection, whoever is at the other end sees your IP address.

Names of videos in "Personal", of private videos, and of videos without a film's name are never sent for posters.

Other apps only see Mira's own notification and what Android shows of anything that plays, such as the title on the lock screen.

## Permissions

| Permission | Why |
|---|---|
| Videos | To list and play them. You can also allow only some |
| All files | Off until you allow it. For videos in hidden folders, for rare types that Android doesn't count as videos, for subtitle files next to a video, and for private videos |
| Fingerprint and screen lock | To open private videos, "Personal" or the whole app. Android does the check, Mira only learns yes or no |
| Install apps | For new versions of Mira itself. The app checks the file, and Android only installs it with the same signature |
| Internet, network state | For the connections above, and to wait for Wi-Fi |
| Notifications, background work | To show how far downloads are, and to go on with only the sound or with making a video smaller |

## See for yourself

Everything is in this repository. Each version is built by GitHub from the code you see here, in
[Actions](../../actions). Every library is pinned to a checksum in `gradle/verification-metadata.xml`, so a changed one stops the build.
