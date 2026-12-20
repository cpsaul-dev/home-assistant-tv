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

## Clean Your TV 3.6.6

Apply [the incremental patch](clean-your-tv-3.6.6.patch) to the Casa edition of Clean Your TV 3.6.5 with `git apply`. Clean Your TV 3.6.5 was built outside this repository, and its patch is not in `docs`. The 3.6.6 patch therefore does not apply on top of 3.6.4.

Home shows only the favourites, as one row in the dock band, followed by a fixed **Hogar** tile. The tile opens `OPEN_QUICK_HOME` and falls back to `OPEN_HOME`. It is hidden when Home is not installed. It replaces the separate Casa button in the header. When no app is a favourite, the row shows only the Hogar tile and the hint "Add apps from Settings → All apps". The header, clock, date and settings button do not change. Focus starts on the first favourite. Up moves to the header, and Down does nothing.

**All apps**, in the settings menu, shows the full grid. To add an app to the favourites or remove one, hold OK on its tile. Back or leaving Home returns to the favourites. The launcher setting **Show all apps on Home** is off by default. Turned on, it restores the previous layout. The release APK is version 3.6.6 (code 21). As in 3.6.5, it is signed with the debug key.
