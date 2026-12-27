package bruhcollective.itaysonlab.jetispot.ui.dac

import androidx.compose.runtime.Immutable
import com.google.protobuf.MessageLite
import com.spotify.dac.player.v1.proto.PlayCommand

@Immutable
data class DacToolbarUi(
    val dayPartMessage: String,
    val profileImageUri: String?,
    val actions: List<DacToolbarActionUi>,
)

@Immutable
data class DacToolbarActionUi(
    val kind: Kind,
    val navigateUri: String,
    val title: String,
) {
    enum class Kind {
        Feed,
        History,
        Settings,
    }
}

@Immutable
data class DacFacetUi(
    val value: String,
    val title: String,
)

@Immutable
data class DacShortcutUi(
    val navigateUri: String,
    val imageUri: String,
    val imagePlaceholder: String,
    val title: String,
)

@Immutable
data class DacCarouselCardUi(
    val key: String,
    val title: String,
    val subtitle: String,
    val navigateUri: String,
    val imageUri: String,
    val imagePlaceholder: String,
)

@Immutable
sealed interface DacUiItem {
    val key: String
    val contentType: String

    @Immutable
    data class FilterBar(
        override val key: String,
        val facets: List<DacFacetUi>,
    ) : DacUiItem {
        override val contentType: String get() = "filter_bar"
    }

    @Immutable
    data class ShortcutRow(
        override val key: String,
        val left: DacShortcutUi,
        val right: DacShortcutUi?,
    ) : DacUiItem {
        override val contentType: String get() = "shortcut_row"
    }

    @Immutable
    data class SectionHeader(
        override val key: String,
        val title: String,
    ) : DacUiItem {
        override val contentType: String get() = "section_header"
    }

    @Immutable
    data class CarouselSection(
        override val key: String,
        val cards: List<DacCarouselCardUi>,
    ) : DacUiItem {
        override val contentType: String get() = "carousel_section"
    }

    @Immutable
    data class SmallActionCard(
        override val key: String,
        val title: String,
        val subtitle: String,
        val navigateUri: String,
        val likeUri: String,
        val imageUri: String,
        val imagePlaceholder: String,
        val playCommand: PlayCommand,
    ) : DacUiItem {
        override val contentType: String get() = "small_action_card"
    }

    @Immutable
    data class MediumActionCard(
        override val key: String,
        val title: String,
        val subtitle: String,
        val contentTypeLabel: String,
        val fact: String,
        val gradientColorInt: Int?,
        val navigateUri: String,
        val likeUri: String,
        val imageUri: String,
        val imagePlaceholder: String,
        val playCommand: PlayCommand,
    ) : DacUiItem {
        override val contentType: String get() = "medium_action_card"
    }

    @Immutable
    data class PromoCard(
        override val key: String,
        val title: String,
        val subtitle: String,
        val gradientColorInt: Int?,
        val navigateUri: String,
        val logoImageUri: String,
        val imagePlaceholder: String,
        val playCommand: PlayCommand,
    ) : DacUiItem {
        override val contentType: String get() = "promo_card"
    }

    @Immutable
    data class RecsplanationHeading(
        override val key: String,
        val title: String,
        val subtitle: String,
        val navigateUri: String,
        val imageUri: String,
    ) : DacUiItem {
        override val contentType: String get() = "recsplanation_heading"
    }

    @Immutable
    data class RecsplanationSingleText(
        override val key: String,
        val text: String,
        val startInclusive: Int,
        val endExclusive: Int,
        val navigateUri: String,
        val imageUri: String,
    ) : DacUiItem {
        override val contentType: String get() = "recsplanation_single_text"
    }

    @Immutable
    data class RawProto(
        override val key: String,
        val message: MessageLite,
    ) : DacUiItem {
        override val contentType: String get() = message.javaClass.simpleName
    }
}
