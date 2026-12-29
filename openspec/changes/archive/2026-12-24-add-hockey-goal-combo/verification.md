# Hockey Goal Play-Test

From the repository root, build the JVM app and generate the two small opening replays:

```sh
./gradlew build -x generateDemoGif writeHockeyGoalBrowserFixtures
```

Start the app in a separate terminal:

```sh
java -Dremimho.browser.open=false -jar build/quarkus-app/quarkus-run.jar
```

With Playwright available, run:

```sh
node src/main/resources/META-INF/resources/test/hockeyGoal.browser.mjs
```

`HOCKEY_TEST_URL` selects a different running server (default `http://localhost:8080`). Set
`PLAYWRIGHT_MODULE` to a Playwright module URL if it is installed outside the project, or
`CHROME_PATH` to an existing Chrome executable. The opening replays are generated under
`build/hockey-goal/`; they contain starting states only, not precomputed contacts or goals.

The play-test imports each opening through the replay API. In the custom rounds the browser imports
and applies five lines, then four, using the Passing Combinations dialog. It checks the live score
and the text drawn on the canvas. In the bot round it checks the server-owned Power Play lines and
the placement pause, resumes to score a Hockey Goal, and verifies placement after Reset. The 15-second
replacement cooldown is exercised with logical time in `PowerPlayTest`.

To verify native resource inclusion, run the same browser test with `HOCKEY_TEST_URL` pointed at a
native executable built from this change. The bot round exercises the catalog read from the
application classpath; running against the JVM app does not verify native resource inclusion.
