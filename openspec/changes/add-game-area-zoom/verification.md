# Arena Zoom Verification

Run `npm test` and `npm run build` in `src/main/resources/META-INF/resources`. Use the JVM app
for the browser test. From the repository root:

```sh
./gradlew build -x generateDemoGif determinismParity determinismParity2d
java -Dremimho.browser.open=false -jar build/quarkus-app/quarkus-run.jar
```

In a second terminal with Playwright available:

```sh
node src/main/resources/META-INF/resources/test/arena_zoom.browser.mjs
```

The test defaults to `http://localhost:8080`. `ARENA_TEST_URL` overrides the URL; `ARENA_ENGINE`
selects `chromium`, `firefox` or `webkit`. `ARENA_BROWSER_PATH` and `PLAYWRIGHT_MODULE` point at
an installed browser executable and Playwright module if needed. Set `ARENA_SCREENSHOTS` to an
existing directory for desktop and narrow screenshots.

## Local results

- Installed desktop Chrome and bundled Playwright Firefox on Windows passed for both arenas.
  The tests cover the ladder and fixed footprint, scroll bounds, pointer and resize anchors,
  mouse and Space pans, touch arbitration, 2D wire coordinates and erasing, Tunnel targets,
  keyboard focus, room and mode changes, and reload. Chrome also passed trusted pinch input
  at a narrow viewport with no page zoom. This is not a physical mobile run.
- The socket tests observed no gameplay commands during zoom or pan, including when paused,
  timeshifting and replaying. An independent page kept its 100% setting. The separate evidence
  comparing decoded snapshots and replay contents across all of those browser states is pending.
- Frontend tests, production build and the JVM suite passed. State hash vectors, tunnel golden
  traces and all 12 historical 2D traces matched. No server, protocol, replay or deterministic
  fixture was changed.
- The cached Playwright WebKit executable launched on Windows but timed out waiting for the game
  WebSocket to connect, including on a run without socket interception. Arena checks did not run
  in that engine. Branded Edge, Safari, Chrome on Android and Safari on iOS still need smoke runs.
