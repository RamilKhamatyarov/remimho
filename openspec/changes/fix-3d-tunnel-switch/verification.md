# Tunnel Switch Verification

Run `npm test` and `npm run build` in `src/main/resources/META-INF/resources`. From the repository
root, `./gradlew build -x generateDemoGif` packages the JVM app and runs the existing Kotlin tests,
including `TunnelModeTest` and `TunnelWebSocketTest`.

To reproduce the Playwright run, start the packaged app:

```sh
java -Dremimho.browser.open=false -jar build/quarkus-app/quarkus-run.jar
```

Then run from the repository root:

```sh
node src/main/resources/META-INF/resources/test/tunnel.browser.mjs
```

The test defaults to `http://localhost:8080`; set `TUNNEL_TEST_URL` for another local port.
It uses Playwright Chromium, or `CHROME_PATH` for an installed Chrome. `PLAYWRIGHT_MODULE` can
point at a Playwright module outside the project. `TUNNEL_SCREENSHOTS` can point at an existing
directory to save desktop and mobile tunnel screenshots.

**Local browser result:** Chrome against the packaged JVM app passed at 1200x900 and 390x760.
A fresh, pointer-touched, paused and scored room each switched on the first confirmed request.
Cancel, Escape and backdrop dismissal did not send a request, and the in-page dialog opened with
native confirmation blocked. The test also
verified focus restoration, keyboard and touch confirmation, pending duplicate suppression,
2D input during pending, known and missing/unknown errors, timeout, retry, disabled mode,
disconnect/reconnect without resending, delayed snapshot precedence, and unchanged room URL and
socket across successful switches. The existing canvas-motion and replay smoke checks still passed.

The implementation changes only the frontend and its tests. The Kotlin switch gate, wire message
shape, replay data and physics are unchanged.
