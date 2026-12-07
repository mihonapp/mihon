package tachiyomi.source.local.filter

import eu.kanade.tachiyomi.source.model.Filter
import tachiyomi.i18n.MR
import tachiyomi.source.local.LocalSourceStringProvider

sealed class OrderBy(stringProvider: LocalSourceStringProvider, selection: Selection) : Filter.Sort(
    stringProvider.getString(MR.strings.local_filter_order_by),
    arrayOf(
        stringProvider.getString(MR.strings.title),
        stringProvider.getString(MR.strings.date),
    ),
    selection,
) {
    class Popular(stringProvider: LocalSourceStringProvider) : OrderBy(stringProvider, Selection(0, true))
    class Latest(stringProvider: LocalSourceStringProvider) : OrderBy(stringProvider, Selection(1, false))
}
