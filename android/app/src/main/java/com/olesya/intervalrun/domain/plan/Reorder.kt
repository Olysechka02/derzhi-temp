package com.olesya.intervalrun.domain.plan

/**
 * Переставить элемент [itemIndex] (индекс в [list]) на место [toMovableIndex] среди переставляемых.
 * Непереставляемые (выполненные, идущий) остаются на своих местах, переставляемые занимают
 * свободные места по порядку. Если [itemIndex] не переставляемый — список не меняется.
 */
fun <T> moveAmongMovable(list: List<T>, itemIndex: Int, toMovableIndex: Int, movable: (T) -> Boolean): List<T> {
    val item = list.getOrNull(itemIndex) ?: return list
    if (!movable(item)) return list
    val rest = list.filter(movable).toMutableList()
    val from = rest.indexOf(item)
    val to = toMovableIndex.coerceIn(0, rest.size - 1)
    if (from == to) return list
    rest.add(to, rest.removeAt(from))
    val it = rest.iterator()
    return list.map { e -> if (movable(e)) it.next() else e }
}
