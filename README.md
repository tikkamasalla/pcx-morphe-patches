# PC Express patches for Morphe

Patches for the PC Express grocery app, for use with Morphe. The bundle has 11 patches that are on by default, plus one debug patch that is off by default.

## Compatible app

| App | Package | Version | Version code |
| --- | --- | --- | --- |
| PC Express | pc.express.grocery.pickup | 26.9.11 | 580 |

Only this version is supported. The patches find their targets by shape in the app's code, so another version will most likely fail to patch or patch wrongly.

## Patches

On by default:

- Dark mode: a dark theme that follows the system dark setting, for the older view screens and the Compose screens (search results, cart, Home sections, product pages).
- Dark product photos: in dark mode, product photos lose their white background and sit on the dark tile; other photos are dimmed on a rounded card. Also a deeper brand red for white-on-red buttons.
- Disable trackers: stops AppsFlyer, Medallia, the Facebook SDK, Firebase Analytics, Firebase Performance and Google Mobile Ads from starting.
- Hide home promos: Home keeps the Pickup/Delivery header, My Shop and your account blocks (order status, points, time slot, alerts, lists); ad slots are removed.
- Hide sponsored listings: removes sponsored products, sponsored brand banners and sponsored carousels, so the grids close up without empty slots.
- Keep scroll position: after Back, the page and product grids return to where you were.
- Mod settings: adds a Mod settings screen to the side menu with a switch for each feature, and extra hides (Related Items, Bestsellers and Recently Viewed on product pages, disclaimers, the Browse and Deals tabs).
- Outside reviews: adds star ratings to tiles that have none, a rating row on product pages, and a sheet with the histogram, star filter and review texts.
- Remove barcode scanning from search: removes the barcode icon in the search bar and the "Scan Product Barcode" row under the empty search field.
- Safe delivery tip: the tip screen keeps your chosen amount when the cart refreshes, remembers the last saved tip as the next preselection and warns if the server saved a different amount.
- Zero sugar tag: adds " · Zero Sugar" or " · Diet" to titles of products that are zero sugar or diet but do not say so in their title.

Off by default:

- Log SDUI components: a debug patch that logs every parsed server-driven component to logcat with the tag PCXSDUI.

## Add the source in Morphe Manager

1. Open Morphe Manager and tap **Sources** in the bottom bar.
2. Tap **+** and choose the **Remote** tab.
3. Paste `github.com/tikkamasalla/pcx-morphe-patches` and tap **Add**.
4. The source appears as "PC Express patches" with 12 patches (the 11 above and the debug one under Expert) and PC Express 26.9.11 (580) on the Apps screen.

Manager reads `patches-bundle.json` from this repository and downloads the bundle from the release it points to. The direct link `https://raw.githubusercontent.com/tikkamasalla/pcx-morphe-patches/main/patches-bundle.json` also works as a source URL.

Known limit: patching on the phone itself does not work yet. The Dark mode patch recolours a PNG with `javax.imageio`, which the Java runtime inside Morphe Manager does not have, so Manager stops with `NoClassDefFoundError: javax/imageio/ImageIO` after about 15 seconds. Patch with the Morphe desktop CLI (`morphe-desktop` jar, 2.3.0) instead, on a PC or a build server, and install the result.

## Reviews data

The Outside reviews patch shows ratings and review texts from the public mirror at [tikkamasalla/ca-grocery-reviews](https://github.com/tikkamasalla/ca-grocery-reviews). A star index built from that mirror is bundled in the patch, so most tile ratings need no request. The review texts are fetched from the mirror when the sheet is opened and cached on the phone for 14 days. Ratings from other stores are looked up from their public pages by product text.

## Building

The patches are plain Kotlin classes compiled against the patcher classes inside the Morphe CLI jar, then packed as an `.mpp`. Set the path to the CLI jar in `patches/build.gradle.kts` and run `./gradlew jar`; the bundle is written to `patches/build/libs/`. The extension dex files in `patches/src/main/resources/extensions` are built from `extension/src` with `extension/build-ext.ps1` (edit the toolchain paths at the top). The release `.mpp` is that jar plus a `classes.dex` made from its classes with `d8` (Morphe Manager refuses a bundle without a dex entry).

## License

GPL v3, see `LICENSE`.
