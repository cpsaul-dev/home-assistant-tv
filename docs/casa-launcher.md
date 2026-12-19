# Casa launcher integration

Use explicit package names so the launcher opens the intended app. Add the Casa package names to the Android manifest package visibility queries.

| Entry | Package | Intent action |
| --- | --- | --- |
| Favorites panel | `org.homeruntime.tv` | `org.homeruntime.tv.OPEN_QUICK_HOME` |
| Full dashboard | `org.homeruntime.tv` | `org.homeruntime.tv.OPEN_HOME` |
| Server settings | `org.casa.runtimecore` | `org.homeruntime.tv.OPEN_SERVER_SETTINGS` |
| Legacy server fallback | `org.homeruntime.tv.server` | `org.homeruntime.tv.OPEN_SERVER_SETTINGS` |

Resolve the favorites intent first, and fall back to the full dashboard for older clients. Open server settings only from the settings menu. In the full dashboard, hold a device tile to add or remove a favorite.

The Clean Your TV launcher is based on [the MIT-licensed upstream project](https://github.com/gathin23/cleanyourtv). See [its license](clean-your-tv-LICENSE.txt).

The [Casa integration patch](https://github.com/cpsaul-dev/home-assistant-tv/releases/download/v0.2.0-preview.1/clean-your-tv-casa.patch) applies to Clean Your TV revision `b3ba652`.

## Clean Your TV 3.6.4 and Home 0.3.103

Apply [the incremental patch](clean-your-tv-3.6.4.patch) to the Casa edition of Clean Your TV 3.6.3 with `git apply`. The current Casa Server package takes precedence. The launcher passes no server address or credentials to Home.

In the TV shortcut or the full Home settings, open **Home screen sensors**, select readings and save. No readings appear until selected. Closing cancels edits. Hidden entities remain excluded. Selection is local to this TV and connection profile. The main dashboard and device favourites are unchanged. During an outage the visible TV panel retries after up to five seconds between completed attempts. The Android default home app is independent of this integration.
