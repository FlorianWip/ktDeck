package de.florianwip.ktdeck.workspaces

import de.florianwip.ktdeck.i18n.DeckStrings
import de.florianwip.ktdeck.i18n.LocalizedInputException
import de.florianwip.ktdeck.i18n.TextId
import de.florianwip.ktdeck.i18n.UiMessage
import de.florianwip.ktdeck.i18n.message
import de.florianwip.ktdeck.i18n.requireUi
import java.math.BigDecimal
import java.math.BigDecimal.ONE
import java.math.BigDecimal.TWO
import java.math.BigDecimal.ZERO
import java.nio.file.Path
import java.util.Properties
import java.util.UUID

/** Persistent desktop workspace. Live connections and editor buffers belong to their panes. */
internal class WorkspaceState(val selected: Int, tabs: List<Tab>) {
    val tabs = tabs.toList()

    init {
        requireUi(selected in this.tabs.indices) { message(TextId.INVALID_SELECTED_TAB) }
    }

    enum class Mode(val label: TextId) {
        EDITOR(TextId.TEXT_EDITOR), SSH(TextId.SSH), TERMINAL(TextId.TERMINAL), SFTP(TextId.SFTP),
        DOCKER(TextId.DOCKER), EMPTY(TextId.EMPTY)
    }

    enum class Direction(val side: GridSide) {
        LEFT(GridSide.LEFT), RIGHT(GridSide.RIGHT), ABOVE(GridSide.ABOVE), BELOW(GridSide.BELOW)
    }

    @ConsistentCopyVisibility
    data class Rect private constructor(internal val geometry: GridRect<BigDecimal>) {
        constructor(x: BigDecimal, y: BigDecimal, right: BigDecimal, bottom: BigDecimal) :
            this(GridRect(x.stripTrailingZeros(), y.stripTrailingZeros(), right.stripTrailingZeros(), bottom.stripTrailingZeros()))

        val x: BigDecimal get() = geometry.x
        val y: BigDecimal get() = geometry.y
        val right: BigDecimal get() = geometry.right
        val bottom: BigDecimal get() = geometry.bottom

        init {
            requireUi(x >= ZERO && y >= ZERO && right <= ONE && bottom <= ONE) { message(TextId.INVALID_PANE_BOUNDS) }
        }

        companion object {
            fun of(geometry: GridRect<BigDecimal>): Rect =
                Rect(geometry.x, geometry.y, geometry.right, geometry.bottom)
        }
    }

    class Pane(
        val id: UUID,
        val bounds: Rect,
        val mode: Mode,
        val profile: UUID?,
        val local: String?,
        val remote: String?,
        file: Path?,
        editorFiles: List<Path> = listOfNotNull(file),
    ) {
        val editorFiles: List<Path> = if (mode == Mode.EDITOR) editorFiles.distinct() else emptyList()
        val file: Path? = if (mode == Mode.EDITOR) file?.takeIf { it in this.editorFiles } else file

        fun position(next: Rect): Pane = Pane(id, next, mode, profile, local, remote, file, editorFiles)

        fun contents(next: Mode, target: UUID?, localPath: String?, remotePath: String?, textFile: Path?): Pane =
            Pane(id, bounds, next, target, localPath, remotePath, textFile)

        fun editorTabs(files: List<Path>, selected: Path?): Pane =
            Pane(id, bounds, Mode.EDITOR, null, null, null, selected, files)

        companion object {
            fun empty(bounds: Rect): Pane = Pane(UUID.randomUUID(), bounds, Mode.EMPTY, null, null, null, null)
        }
    }

    class Tab(val id: UUID, val name: String, panes: List<Pane>, val defaultNameNumber: Int? = null) {
        val panes = panes.toList()

        init {
            requireUi(this.panes.size in 1..MAX_PANES) { message(TextId.INVALID_PANE_LIMIT) }
        }

        fun named(title: String): Tab = Tab(id, title, panes)

        fun nameMessage(): UiMessage = defaultNameNumber?.let { message(TextId.WORKSPACE_NUMBER, it) } ?: message(TextId.DETAIL, name)

        fun displayName(strings: DeckStrings): String = strings(nameMessage())

        fun withPanes(next: List<Pane>): Tab = Tab(id, name, next, defaultNameNumber)

        fun withNewId(): Tab = Tab(UUID.randomUUID(), name, panes, defaultNameNumber)

        fun split(paneId: UUID, vertical: Boolean): Tab {
            if (panes.size >= MAX_PANES) throw LocalizedInputException(message(TextId.MAX_PANES_REACHED))
            val next = buildList(panes.size + 1) {
                for (pane in panes) {
                    if (pane.id != paneId) {
                        add(pane)
                        continue
                    }
                    val (first, second) = pane.bounds.geometry.split(vertical) { start, end ->
                        start.add(end).divide(TWO)
                    }
                    add(pane.position(Rect.of(first)))
                    add(Pane.empty(Rect.of(second)))
                }
            }
            return withPanes(next)
        }

        fun neighbors(paneId: UUID, direction: Direction): List<Pane> {
            val selected = panes.first { it.id == paneId }
            return WorkspaceGrid.mergeableNeighbors(selected.bounds.geometry, panes, direction.side) { it.bounds.geometry }
        }

        fun merge(paneId: UUID, direction: Direction): Tab {
            val adjacent = neighbors(paneId, direction)
            requireUi(adjacent.isNotEmpty()) { message(TextId.MERGE_NOT_RECTANGULAR) }
            val removed = adjacent.mapTo(HashSet()) { it.id }
            val side = direction.side
            val outside = adjacent.first().bounds.geometry.edge(side)
            val next = panes.filterNot { it.id in removed }.map { pane ->
                if (pane.id == paneId) {
                    pane.position(Rect.of(pane.bounds.geometry.withEdge(side, outside)))
                } else {
                    pane
                }
            }
            return withPanes(next)
        }

        fun closePane(paneId: UUID): Tab {
            val closed = panes.first { it.id == paneId }.bounds.geometry
            var replacement: List<Pane> = emptyList()
            var side: GridSide? = null
            for (direction in GridSide.entries) {
                val candidates = WorkspaceGrid.coveringNeighbors(closed, panes, direction) { it.bounds.geometry }
                if (candidates.isNotEmpty() && (replacement.isEmpty() || candidates.size < replacement.size)) {
                    replacement = candidates
                    side = direction
                }
            }
            if (side == null) {
                return withPanes(panes.map { pane ->
                    if (pane.id == paneId) pane.contents(Mode.EMPTY, null, null, null, null) else pane
                })
            }

            val grown = replacement.mapTo(HashSet()) { it.id }
            val expandedSide = side.opposite()
            val outside = closed.edge(expandedSide)
            val next = panes.filterNot { it.id == paneId }.map { pane ->
                if (pane.id in grown) {
                    pane.position(Rect.of(pane.bounds.geometry.withEdge(expandedSide, outside)))
                } else {
                    pane
                }
            }
            return withPanes(next)
        }

        fun moveBoundary(vertical: Boolean, from: BigDecimal, to: BigDecimal): Tab = withPanes(
            panes.map { pane ->
                pane.position(Rect.of(pane.bounds.geometry.moveBoundary(vertical, from, to)))
            },
        )

        fun validateGeometry() {
            requireUi(panes.map { it.id }.toSet().size == panes.size) { message(TextId.DUPLICATE_PANE) }
            WorkspaceGrid.validate(panes.map { it.bounds.geometry }, ZERO, ONE)
        }

        companion object {
            fun empty(name: String): Tab =
                Tab(UUID.randomUUID(), name, listOf(Pane.empty(Rect(ZERO, ZERO, ONE, ONE))))

            fun empty(number: Int): Tab =
                Tab(UUID.randomUUID(), DeckStrings.english(TextId.WORKSPACE_NUMBER, number),
                    listOf(Pane.empty(Rect(ZERO, ZERO, ONE, ONE))), number)
        }
    }

    fun properties(): Properties = Properties().apply {
        setProperty("tabs", tabs.size.toString())
        setProperty("selected", selected.toString())
        for ((index, tab) in tabs.withIndex()) {
            val prefix = "tab.$index."
            setProperty("${prefix}id", tab.id.toString())
            setProperty("${prefix}name", tab.name)
            setProperty("${prefix}defaultNameNumber", tab.defaultNameNumber?.toString().orEmpty())
            setProperty("${prefix}panes", tab.panes.size.toString())
            for ((paneIndex, pane) in tab.panes.withIndex()) {
                val key = "${prefix}pane.$paneIndex."
                val rect = pane.bounds
                setProperty("${key}id", pane.id.toString())
                setProperty("${key}rect", listOf(rect.x, rect.y, rect.right, rect.bottom).joinToString(" ") { it.toPlainString() })
                setProperty("${key}mode", pane.mode.name)
                pane.profile?.let { setProperty("${key}profile", it.toString()) }
                pane.local?.let { setProperty("${key}local", it) }
                pane.remote?.let { setProperty("${key}remote", it) }
                pane.file?.let { setProperty("${key}file", it.toString()) }
                if (pane.mode == Mode.EDITOR) {
                    setProperty("${key}editorFiles", pane.editorFiles.size.toString())
                    for ((fileIndex, file) in pane.editorFiles.withIndex()) {
                        setProperty("${key}editorFile.$fileIndex", file.toString())
                    }
                }
            }
        }
    }

    companion object {
        const val MAX_PANES = WorkspaceGrid.MAX_PANES
        private val legacyTabName = Regex("Arbeitsbereich ([1-9][0-9]*)")

        fun initial(): WorkspaceState = WorkspaceState(0, listOf(Tab.empty(1)))

        fun parse(values: Properties): WorkspaceState {
            if (!values.containsKey("tabs")) return initial()
            val count = values.getProperty("tabs", "").toInt()
            requireUi(count in 1..values.size) { message(TextId.INVALID_TAB_COUNT) }
            val ids = HashSet<UUID>()
            val tabs = List(count) { index ->
                val prefix = "tab.$index."
                val paneCount = values.getProperty("${prefix}panes", "").toInt()
                requireUi(paneCount in 1..MAX_PANES) { message(TextId.INVALID_PANE_COUNT) }
                val panes = List(paneCount) { readPane(values, "${prefix}pane.$it.") }
                val id = UUID.fromString(values.getProperty("${prefix}id", ""))
                requireUi(ids.add(id)) { message(TextId.DUPLICATE_TAB) }
                val name = values.getProperty("${prefix}name")
                val storedNumber = values.getProperty("${prefix}defaultNameNumber")
                val number = when {
                    storedNumber != null -> storedNumber.toIntOrNull()?.takeIf { it > 0 }
                    name == null -> index + 1
                    else -> legacyTabName.matchEntire(name)?.groupValues?.get(1)?.toIntOrNull()
                }
                Tab(id, name ?: DeckStrings.english(TextId.WORKSPACE_NUMBER, index + 1), panes, number)
                    .also { it.validateGeometry() }
            }
            return WorkspaceState(values.getProperty("selected", "0").toInt(), tabs)
        }

        private fun readPane(values: Properties, key: String): Pane {
            val parts = values.getProperty("${key}rect", "").split(' ').dropLastWhile(String::isEmpty)
            requireUi(parts.size == 4) { message(TextId.INVALID_PANE_POSITION) }
            val bounds = Rect(parts[0].toBigDecimal(), parts[1].toBigDecimal(), parts[2].toBigDecimal(), parts[3].toBigDecimal())
            val profile = values.getProperty("${key}profile")?.let(UUID::fromString)
            val file = values.getProperty("${key}file")?.let { Path.of(it) }
            val mode = Mode.valueOf(values.getProperty("${key}mode", ""))
            val editorFiles = if (mode == Mode.EDITOR && values.containsKey("${key}editorFiles")) {
                readEditorFiles(values, key)
            } else listOfNotNull(file)
            return Pane(
                UUID.fromString(values.getProperty("${key}id", "")), bounds, mode, profile,
                values.getProperty("${key}local"), values.getProperty("${key}remote"), file, editorFiles,
            )
        }

        private fun readEditorFiles(values: Properties, key: String): List<Path> {
            val count = values.getProperty("${key}editorFiles").toInt()
            requireUi(count in 0..values.size) { message(TextId.INVALID_EDITOR_TAB_COUNT) }
            return List(count) { index ->
                val file = values.getProperty("${key}editorFile.$index") ?: throw LocalizedInputException(message(TextId.MISSING_EDITOR_PATH))
                Path.of(file)
            }
        }
    }
}
