package com.osama.stillframe.editor

/** One splice and two tiny headers per action. No pixels or full project copies. */
private class Change(before: Recipe, after: Recipe) {
    private val oldHeader = before.copy(objects=emptyList())
    private val newHeader = after.copy(objects=emptyList())
    private val first: Int
    private val old: List<Mark>
    private val new: List<Mark>
    val bytes: Long
    init {
        val a = before.objects
        val b = after.objects
        var start = 0
        val n = minOf(a.size,b.size)
        while (start < n && a[start] === b[start]) start++
        var end = 0
        while (end < n-start && a[a.lastIndex-end] === b[b.lastIndex-end]) end++
        first=start
        old=a.subList(start,a.size-end).toList()
        new=b.subList(start,b.size-end).toList()
        // Conservative upper bound, counting a retained path again if also referenced elsewhere.
        bytes = 640L + (old + new).sumOf { 320L + it.points.size*40L + it.text.length*2L }
    }
    fun replay(current: Recipe, forward: Boolean): Recipe {
        val remove = if (forward) old else new
        val insert = if (forward) new else old
        val list = if (remove.isEmpty() && insert.isEmpty()) current.objects else buildList {
            addAll(current.objects.subList(0,first))
            addAll(insert)
            addAll(current.objects.subList(first+remove.size,current.objects.size))
        }
        return (if (forward) newHeader else oldHeader).copy(objects=list)
    }
}

class HistoryController(private val limit: Int = 50, private val budget: Long = 8L*1024*1024) {
    private val undo = ArrayDeque<Change>()
    private val redo = ArrayDeque<Change>()
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()
    val count get() = undo.size
    val cost get() = undo.sumOf { it.bytes } + redo.sumOf { it.bytes }
    fun clear() { undo.clear(); redo.clear() }
    fun record(previous: Recipe, next: Recipe) {
        if (previous == next) return
        redo.clear()
        undo.addLast(Change(previous,next))
        while (undo.isNotEmpty() && (undo.size>limit || cost>budget)) undo.removeFirst()
    }
    fun undo(current: Recipe): Recipe {
        val c = undo.removeLastOrNull() ?: return current
        redo.addLast(c)
        return c.replay(current,false)
    }
    fun redo(current: Recipe): Recipe {
        val c = redo.removeLastOrNull() ?: return current
        undo.addLast(c)
        return c.replay(current,true)
    }
}
