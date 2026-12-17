package dev.remotepi

internal fun Session.isChildOf(other: Session) = live && other.live && parent == other.id && id != other.id &&
    (parentPiId.isBlank() || parentPiId == other.piId)

internal data class SessionRow(val session: Session, val depth: Int, val children: Int)

internal fun sessionTree(sessions: List<Session>, expanded: Set<String>): List<SessionRow> {
    val byId = sessions.associateBy { it.id }
    val children = sessions.groupBy { child -> byId[child.parent]?.takeIf { child.isChildOf(it) }?.id }
    val seen = mutableSetOf<String>()
    val rows = mutableListOf<SessionRow>()
    val pending = ArrayDeque<Pair<Session, Int>>()
    for (root in children[null].orEmpty()) {
        pending.add(root to 0)
        while (pending.isNotEmpty()) {
            val (session, depth) = pending.removeLast()
            if (!seen.add(session.id)) continue
            val family = children[session.id].orEmpty()
            if (depth >= 0) rows.add(SessionRow(session, depth, family.size))
            val next = if (depth >= 0 && session.id in expanded) depth + 1 else -1
            for (child in family.asReversed()) pending.add(child to next)
        }
    }
    // A cycle has no root. Keep these sessions accessible as separate rows.
    for (session in sessions) if (session.id !in seen) rows.add(SessionRow(session, 0, 0))
    return rows
}
