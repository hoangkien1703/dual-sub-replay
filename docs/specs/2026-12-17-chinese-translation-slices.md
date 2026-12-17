# Keep Chinese translations on their requested rows

Contributor request. A Latin name can cause a false space at a stored Chinese translation boundary.
Use the same adjacent-character rule for joining AI rows and reconstructing the
split. Keep the existing fallback for a prefix that does not match the sentence.
Ask for actions and qualifiers on the English row where they occur for English
to Chinese only. Keep provider selection, request count and stored data unchanged.

Verify a mixed-script round trip and the prompt language matrix with local tests.
This cannot guarantee that the model will follow a requested boundary.

Release intent is a patch in the next regular app release. No version or signing changes.

Local verification passed on JDK 21. Gradle ran formatCheck, complexityCheck and testDebugUnitTest (2066 tests, one skipped).
