// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs.series.editbulk

import snd.komelia.ui.dialogs.FieldOfSeveral
import snd.komelia.ui.dialogs.MetadataChecks
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.oshai.kotlinlogging.KotlinLogging
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaReferentialApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.dialogs.tabs.DialogTab
import snd.komga.client.common.patch
import snd.komga.client.common.patchLists
import snd.komga.client.series.KomgaSeriesMetadataUpdateRequest

private val logger = KotlinLogging.logger("snd.komelia.ui.dialogs.series.editbulk.SeriesBulkEditDialogViewModel")

class SeriesBulkEditDialogViewModel(
    val series: List<KomeliaSeries>,
    val onDialogDismiss: () -> Unit,
    private val seriesApi: KomgaSeriesApi,
    private val referentialApi: KomgaReferentialApi,
    private val notifications: AppNotifications,
) {
    private val statusField = FieldOfSeveral.of(series, null) { it.metadata.status }
    var status by statusField

    private val statusLockField = FieldOfSeveral.of(series, false) { it.metadata.statusLock }
    var statusLock by statusLockField

    private val languageField = FieldOfSeveral.of(series, null) { it.metadata.language }
    var language by languageField

    private val languageLockField = FieldOfSeveral.of(series, false) { it.metadata.languageLock }
    var languageLock by languageLockField

    private val readingDirectionField = FieldOfSeveral.of(series, null) { it.metadata.readingDirection }
    var readingDirection by readingDirectionField

    private val readingDirectionLockField = FieldOfSeveral.of(series, false) { it.metadata.readingDirectionLock }
    var readingDirectionLock by readingDirectionLockField

    private val publisherField = FieldOfSeveral.of(series, null) { it.metadata.publisher }
    var publisher by publisherField
    private val publisherLockField = FieldOfSeveral.of(series, false) { it.metadata.publisherLock }
    var publisherLock by publisherLockField

    private val ageRatingField = FieldOfSeveral.of(series, null) { it.metadata.ageRating }
    var ageRating by ageRatingField

    private val ageRatingLockField = FieldOfSeveral.of(series, false) { it.metadata.ageRatingLock }
    var ageRatingLock by ageRatingLockField

    private val genresField = FieldOfSeveral(emptyList<String>())
    var genres by genresField
    private val genresLockField = FieldOfSeveral.of(series, false) { it.metadata.genresLock }
    var genresLock by genresLockField

    private val tagsField = FieldOfSeveral(emptyList<String>())
    var tags by tagsField
    private val tagsLockField = FieldOfSeveral.of(series, false) { it.metadata.tagsLock }
    var tagsLock by tagsLockField

    private val sharingLabelsField = FieldOfSeveral(emptyList<String>())
    var sharingLabels by sharingLabelsField
    private val sharingLabelsLockField = FieldOfSeveral.of(series, false) { it.metadata.sharingLabelsLock }
    var sharingLabelsLock by sharingLabelsLockField

    var allTags: List<String> by mutableStateOf(emptyList())
        private set
    var allGenres: List<String> by mutableStateOf(emptyList())
        private set

    private val generalTab = GeneralTab(this)
    private val tagsTab = TagsTab(this)
    private val sharingTab = SharingTab(this)

    var currentTab by mutableStateOf<DialogTab>(generalTab)

    suspend fun initialize() {
        notifications.runCatchingToNotifications {
            allTags = referentialApi.getTags()
            allGenres = referentialApi.getGenres()
        }.onFailure { logger.catching(it) }
    }

    fun tabs(): List<DialogTab> = listOf(generalTab, tagsTab, sharingTab)

    /** fork: Save stays off while a field holds something that can't be saved. */
    val canSave: Boolean
        get() = MetadataChecks.language(language ?: "") == null && MetadataChecks.ageRating(ageRating) == null

    suspend fun saveChanges() {
        notifications.runCatchingToNotifications {
            series.forEach { one ->
                val seriesMetadata = one.metadata
                val request = KomgaSeriesMetadataUpdateRequest(
                    status = statusField.change { patch(seriesMetadata.status, it) },
                    statusLock = statusLockField.change { patch(seriesMetadata.statusLock, it) },
                    publisher = publisherField.change { patch(seriesMetadata.publisher, it) },
                    publisherLock = publisherLockField.change { patch(seriesMetadata.publisherLock, it) },
                    readingDirection = readingDirectionField.change { patch(seriesMetadata.readingDirection, it) },
                    readingDirectionLock = readingDirectionLockField
                        .change { patch(seriesMetadata.readingDirectionLock, it) },
                    ageRating = ageRatingField.change { patch(seriesMetadata.ageRating, it) },
                    ageRatingLock = ageRatingLockField.change { patch(seriesMetadata.ageRatingLock, it) },
                    language = languageField.change { patch(seriesMetadata.language, it) },
                    languageLock = languageLockField.change { patch(seriesMetadata.languageLock, it) },
                    genres = genresField.change { patchLists(seriesMetadata.genres, it) },
                    genresLock = genresLockField.change { patch(seriesMetadata.genresLock, it) },
                    tags = tagsField.change { patchLists(seriesMetadata.tags, it) },
                    tagsLock = tagsLockField.change { patch(seriesMetadata.tagsLock, it) },
                    sharingLabels = sharingLabelsField.change { patchLists(seriesMetadata.sharingLabels, it) },
                    sharingLabelsLock = sharingLabelsLockField.change { patch(seriesMetadata.sharingLabelsLock, it) },
                )

                seriesApi.update(one.id, request)
            }
            onDialogDismiss()
        }
    }
}
