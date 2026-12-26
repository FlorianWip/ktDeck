# Kotlin implementation review

The review follows the Kotlin conventions used in zerjin and ktInventory. The desktop entry point wires the application directly. State and file operations are grouped by feature, and the code uses typed models, explicit lifecycles and early validation at input boundaries.

| Area | Reviewed implementation |
| --- | --- |
| Shared workspace rules | Splitting, edge coverage and layout validation live in common Kotlin. The desktop adapter preserves exact decimal coordinates, stable pane identities and the existing Properties format. [Layout rules](../src/commonMain/kotlin/de/florianwip/ktdeck/workspaces/WorkspaceGrid.kt), [workspace model](../src/jvmMain/kotlin/de/florianwip/ktdeck/workspaces/WorkspaceState.kt) |
| Compose desktop layout | Pane compositions are keyed by pane ID. Resize handles cover the affected edge spans and retain their gesture state as the geometry updates. [Workspace layout](../src/jvmMain/kotlin/de/florianwip/ktdeck/workspaces/WorkspaceGrid.kt) |
| Editor and file writes | Common Kotlin handles UTF-8 validation, line endings and indentation. Desktop code handles file permissions and checks the original content before replacing a changed file. [UTF-8 documents](../src/commonMain/kotlin/de/florianwip/ktdeck/editors/EditorText.kt), [desktop file access](../src/jvmMain/kotlin/de/florianwip/ktdeck/editors/TextDocument.kt) |
| Connection ownership | Each SFTP pane serializes its operations. Editor files opened remotely retain their originating session, and SSH host verification uses stored fingerprints. [SFTP pane state](../src/jvmMain/kotlin/de/florianwip/ktdeck/files/SftpPaneState.kt), [editor file bindings](../src/jvmMain/kotlin/de/florianwip/ktdeck/editors/EditorFile.kt), [SSH connection](../src/jvmMain/kotlin/de/florianwip/ktdeck/connections/SshConnection.kt) |
| Version and license information | The About feature owns its navigation and offline documents. The release inventory groups notices by resolved module version so Compose can display one entry per library. [About feature](../src/jvmMain/kotlin/de/florianwip/ktdeck/about), [release metadata](../gradle/release-metadata.gradle.kts) |

The common regression scenarios cover rectangular merges, incomplete layouts, resizing, UTF-8 with a byte-order mark and indentation. A direct Kotlin/JDK 25 run also checked an exact 64-pane round trip, legacy editor file restoration, and rejection of an edit after the local file changed externally. For packaged app, drag-and-drop and live session checks, use the desktop checklist. [Development and verification](development.md)

## Review workflow

1. Read the ktDeck entry point and the classes responsible for the feature. When the reference checkouts are available, compare a feature service with `zerjin/news-plugin`'s `NewsServiceImpl.kt`. Compare UI composition with the way `zerjin/jobs-plugin`'s `JobsListMenu.kt` and ktInventory's `DefaultListInventory.kt` keep rendering and action handlers with their feature. Use ktInventory's `ItemBuilder.kt` for examples of KDoc that describes a caller-facing contract.
2. Place the change with its feature. `workspaces` owns pane layout and restoration, `connections` owns profiles and SSH, `files` owns browsing and transfers, `terminals` owns PTYs, and `editors` owns document state. Check that platform-independent rules still compile in `commonMain`.
3. Review the diff for names that describe behavior, direct validation and visible lifecycle boundaries. Resolve avoidable indirection, unused wrappers and Java interop annotations. Recheck the affected operation after each revision, including failure and cancellation paths.
4. Run `./gradlew jvmTest jsNodeTest` and the relevant desktop checklist scenarios. Confirm that GitHub Actions can package the app for the intended platforms. Record checks that could not run with the reason.
