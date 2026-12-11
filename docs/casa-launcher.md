# Casa launcher integration

Use explicit package names so the launcher opens the intended app. Add both Casa package names to the Android manifest package visibility queries.

| Entry | Package | Intent action |
| --- | --- | --- |
| Favorites panel | `org.homeruntime.tv` | `org.homeruntime.tv.OPEN_QUICK_HOME` |
| Full dashboard | `org.homeruntime.tv` | `org.homeruntime.tv.OPEN_HOME` |
| Server settings | `org.homeruntime.tv.server` | `org.homeruntime.tv.OPEN_SERVER_SETTINGS` |

Resolve the favorites intent first, and fall back to the full dashboard for older clients. Open server settings only from the settings menu. In the full dashboard, hold a device tile to add or remove a favorite.

The Clean Your TV launcher is based on [the MIT-licensed upstream project](https://github.com/gathin23/cleanyourtv). See [its license](clean-your-tv-LICENSE.txt).

The [Casa integration patch](https://github.com/cpsaul-dev/home-assistant-tv/releases/download/v0.2.0-preview.1/clean-your-tv-casa.patch) applies to Clean Your TV revision `b3ba652`.
