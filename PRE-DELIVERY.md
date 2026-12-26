# Before anything is delivered

Every item is pass or fail. One fail means no delivery and no link to him. Check the artefact, not
the source: a string in `values-ar/` is not a string on his phone.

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
- [ ] What only his phone can prove is listed as such, in the delivery note.
