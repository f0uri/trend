# Before anything is delivered

Every item is pass or fail. One fail means no delivery and no link to him. Check the artefact, not
the source: a string in a `values-ar/` folder is not a string on his phone.

## The rule this file exists for

**The last solution we reached in an app is the one we work with.** Nothing below is a question to
rediscover; each row is a problem already solved in one of his apps, and the default is to do it
that way again.

| Problem | The solution we already proved | From |
| --- | --- | --- |
| A source that refuses the connection or puts up a challenge | Hidden WebView clears the challenge and takes the cookies, before the first API call, then the cookies ride on every call | Sukun Anime |
| Saving a video | Movies under the app's own folder, MediaStore entry so it appears in the gallery, real progress | Nazla |
| Every user-visible string | Arabic is the default resource set, English the only other one, app name Arabic on an Arabic phone | his rule, twice |
| The tap | The exact `click.wav`, the light haptic, no ripple, on every control | Nazla |
| Updates | GitHub Releases, versionCode compared, certificate verified before install | Nazla |
| YouTube extraction, if it comes up | mweb for the SABR session, PoToken minted in a WebView, one resolver instance not two, last-byte probe not first-byte, 403 means refused not expired | Mochi, Nazla |
| The toolchain | One group from his build checklist, never mixed | his build checklist |

A problem that is not on this table is new. Say so in the delivery note as new, rather than letting
it look like something we already knew.

## 1. Language

- [ ] Arabic is the app's **default** resource set (`values/`), not a locale overlay. A phone in
      Arabic, French or anything that is not English must open the app in Arabic.
- [ ] `values-en/` holds the English copy and nothing else.
- [ ] The app name and the wordmark are Arabic on an Arabic phone.
- [ ] Check it on the APK: `resources.arsc` carries the Arabic app name and the Arabic retry, and
      `locales_config.xml` declares `ar` and `en`.

## 2. A source that can refuse the connection

- [ ] A hidden WebView clears the challenge and picks up its cookies **before the first API call**,
      not as a fallback after a failure.
- [ ] Those cookies go on every call to that source.
- [ ] The clearance is refreshed when a call comes back challenged, and the call is retried once.
- [ ] The challenged state is still named, with a retry, and says plainly which source refused.
- [ ] If the WebView route itself fails, the screen says so instead of pretending the feed is empty.

## 3. Feel

- [ ] Tap sound on every control.
- [ ] Haptic on every control, including the video surface and the like.
- [ ] No ripple, no default Material click.

## 4. Saving

- [ ] The download lands in `Movies/Trend`.
- [ ] It appears in the gallery (MediaStore entry, correct mime type).
- [ ] Progress is real, not a spinner pretending.
- [ ] A finished download says so, and a failure says that instead.

## 5. The design he approved

- [ ] Element for element against the approved render: nothing added, nothing dropped.
- [ ] Counts on the rail only if he asked for them.
- [ ] The accent appears where the design puts it and nowhere else.
- [ ] Type sizes are the readable equivalent of the render, and the deviation is stated in the
      delivery note, not discovered by him.

## 6. Failure states

- [ ] No failure leaves a blank black screen.
- [ ] Every failure state sits on the app's own ground with the wordmark and a way back.

## After the build, before the message

- [ ] The APK is signed with the app's own key, and the certificate matches the one in the secrets.
- [ ] The package name is the app's own and no string of an older app survives in the dex.
- [ ] Which rows of the table above this build actually relies on, and that they are in place.
- [ ] What only his phone can prove is listed as such, in the delivery note.
