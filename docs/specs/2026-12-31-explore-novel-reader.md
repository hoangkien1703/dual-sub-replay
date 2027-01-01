# Explore novel reader

Ship in the next GitHub release. The Play build keeps its existing Explore scope.
Reading a long chapter should not require repeatedly opening a system overlay.

1. Open a clean reader from Translate page. Read visible chapter text in order, follow safe chapter links, choose source and target for the site, change type size, spacing and paper, and resume bookmarked pages.
2. Tap to switch original and translation, hold to peek, double tap for both. Offer paragraph reveal, word study, progressively hide known words, speech with sentence focus, and an explicit AI action with a glossary. Reuse the selected translator and cache results in memory.
3. Read user-selected TXT and EPUB files in spine order. Recognize image text locally on request, including visible web content, pictures and scanned PDF pages. Overlay translations without altering pixels.

Keep book data out of page scripts. Never execute file content, upload images, or start automatic AI. Limit input sizes and page work. Validate chapter extraction and navigation with offline Chromium fixtures, book parsing and reader state with JVM tests, and controls with Compose evidence. Verify recognition, speech, external launch, live sites and gestures on a phone before release.

## Evidence

The offline mobile Chromium test passed. The live public chapter in both locales yielded 97 paragraphs, English and the links for chapters 213 and 215. Both adjacent URLs returned their expected titles. This check loaded HTML and CSS without site scripts. Android device checks and model downloads are separate.

Local Android compilation and 182 targeted JVM tests passed before the final scan navigation changes. Additional Compose fixtures cover the bilingual view in both themes and an image overlay. Screen arrows move by 90% of the current WebView height and rescan on demand. A PDF cover with no recognized words still offers page navigation.

## Review fixes, 2027-01-01

[Claude] EPUB 2 books name the XHTML 1.1 DTD and use HTML characters such as `&mdash;`; both refused the whole book. The plain DOCTYPE is now dropped unread, known characters are replaced, and a file with its own declarations is still skipped. A damaged chapter keeps what came before the damage and the other chapters stay. Pictures inside a book no longer count against its size. Photos turn the way the camera held them (Android 9 and later). Languages picked while a page is still loading belong to that site. A tapped word with a number in it is not spoken by itself. Known limits: text files must be UTF-8 and at most 4 MB, and a picked file does not remember its place after the app closes.

The owner then had two parts removed: the MiCTS launcher, which only opened another app, and the code written for one novel site. More held a single item after that, so Translate selection became a direct button. Chapter arrows need ordinary previous and next links, and the page language comes from Translate page.

## Default web selection

Enable selection in ordinary Explore prose on page load, including sites that suppress text selection. A real tap on a word opens the YouTube tap bar with copy, pronunciation and word lookup. Respect Pronounce tapped words, including when it is off. Long presses keep native selection handles and copy, with a speech action for selected phrases. Support both sides of bilingual pages, with no need to start translation. Skip editable and interactive areas, cancel on scroll or navigation, and never give page JavaScript clipboard or speech commands. Test the scripts in offline Chromium, the word bar and selection in Android fixtures, and local page fixtures. GitHub build for the next release.

## Translate page, design A

The owner chose Modes first. Replace the tall corner menu with a bottom sheet. Put the language pair and swap button first, then the three reading modes with short explanations. Bilingual Read starts selected and always carries the Recommended badge. Keep the current choice visible separately. Preserve the size control for Reading mode, status messages and an explicit HTTPS site switch scoped to this tab. Translate or Apply commits the choices. Closing cancels edits and Off clears automatic translation. Novel reader, Scan screen and Open file are direct shortcuts that use the chosen languages. Translate selection is the fourth shortcut. Cover the default, switching modes, cancellation, auto-translate, tools, narrow screens and both themes in Android tests.
