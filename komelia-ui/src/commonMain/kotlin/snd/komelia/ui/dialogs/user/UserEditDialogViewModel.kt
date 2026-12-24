// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs.user

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cafe.adriel.voyager.core.model.ScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted.Companion.Eagerly
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import snd.komelia.AppNotifications
import snd.komelia.komga.api.KomgaUserApi
import snd.komelia.ui.dialogs.tabs.DialogTab
import snd.komelia.ui.dialogs.user.UserEditDialogViewModel.AgeRestriction.ALLOW_ONLY
import snd.komelia.ui.dialogs.user.UserEditDialogViewModel.AgeRestriction.EXCLUDE
import snd.komelia.ui.dialogs.user.UserEditDialogViewModel.AgeRestriction.NONE
import snd.komga.client.common.patch
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.user.AllowExclude
import snd.komga.client.user.KomgaAgeRestriction
import snd.komga.client.user.KomgaSharedLibrariesUpdate
import snd.komga.client.user.KomgaUser
import snd.komga.client.user.KomgaUserUpdateRequest
import snd.komga.client.user.ROLE_ADMIN
import snd.komga.client.user.ROLE_FILE_DOWNLOAD
import snd.komga.client.user.ROLE_PAGE_STREAMING
import snd.komga.client.user.ROLE_USER

class UserEditDialogViewModel(
    val appNotifications: AppNotifications,
    val user: KomgaUser,
    /** fork: the server's own libraries */
    librariesFlow: Flow<List<KomgaLibrary>>,
    private val userApi: KomgaUserApi,
) : ScreenModel {

    val libraries: StateFlow<List<KomgaLibrary>> = librariesFlow.stateIn(screenModelScope, Eagerly, emptyList())
    var administratorRole by mutableStateOf(user.roleAdmin())
    var pageStreamingRole by mutableStateOf(user.rolePageStreaming())
    var fileDownloadRole by mutableStateOf(user.roleFileDownload())

    var shareAllLibraries by mutableStateOf(user.sharedAllLibraries)
    var sharedLibraries by mutableStateOf(user.sharedLibrariesIds)
        private set

    var ageRestriction by mutableStateOf(AgeRestriction.from(user.ageRestriction))
    var ageRating by mutableIntStateOf(user.ageRestriction?.age ?: 0)
    var labelsAllow by mutableStateOf(user.labelsAllow)
    var labelsExclude by mutableStateOf(user.labelsExclude)


    private val userRolesTab = UserRolesTab(this)
    private val userSharedLibrariesTab = UserSharedLibrariesTab(this)
    private val userContentRestrictionTab = UserContentRestrictionTab(this)
    var currentTab by mutableStateOf<DialogTab>(userRolesTab)

    fun tabs(): List<DialogTab> {
        val tabs = mutableListOf<DialogTab>(userRolesTab)
        if (!user.roleAdmin()) {
            tabs.add(userSharedLibrariesTab)
            tabs.add(userContentRestrictionTab)
        }
        return tabs
    }

    fun addSharedLibrary(libraryId: KomgaLibraryId) {
        sharedLibraries = sharedLibraries.plus(libraryId)
    }

    fun removeSharedLibrary(libraryId: KomgaLibraryId) {
        sharedLibraries = sharedLibraries.minus(libraryId)
    }

    suspend fun saveChanges() {
        val ageRestriction = when (ageRestriction) {
            NONE -> null
            ALLOW_ONLY -> KomgaAgeRestriction(ageRating, AllowExclude.ALLOW_ONLY)
            EXCLUDE -> KomgaAgeRestriction(ageRating, AllowExclude.EXCLUDE)
        }
        val roles = buildSet {
            add(ROLE_USER)
            if (administratorRole) add(ROLE_ADMIN)
            if (fileDownloadRole) add(ROLE_FILE_DOWNLOAD)
            if (pageStreamingRole) add(ROLE_PAGE_STREAMING)
            // fork (24 Dec): those the dialog doesn't show (Kobo sync, KOReader sync): each change took them away
            addAll(user.roles - ROLES_SHOWN)
        }
        val request = KomgaUserUpdateRequest(
            ageRestriction = patch(user.ageRestriction, ageRestriction),
            labelsAllow = patch(user.labelsAllow, labelsAllow),
            labelsExclude = patch(user.labelsExclude, labelsExclude),
            roles = patch(user.roles, roles),
            sharedLibraries = patch(
                KomgaSharedLibrariesUpdate(
                    all = user.sharedAllLibraries,
                    libraryIds = user.sharedLibrariesIds
                ),
                KomgaSharedLibrariesUpdate(
                    all = shareAllLibraries,
                    libraryIds = sharedLibraries
                )
            )

        )

        appNotifications.runCatchingToNotifications {
            userApi.updateUser(user.id, request)
        }
    }

    private companion object {
        val ROLES_SHOWN = setOf(ROLE_USER, ROLE_ADMIN, ROLE_FILE_DOWNLOAD, ROLE_PAGE_STREAMING)
    }

    enum class AgeRestriction {
        NONE,
        ALLOW_ONLY,
        EXCLUDE;

        companion object {
            fun from(komga: KomgaAgeRestriction?): AgeRestriction {
                return when (komga?.restriction) {
                    AllowExclude.ALLOW_ONLY -> ALLOW_ONLY
                    AllowExclude.EXCLUDE -> EXCLUDE
                    null -> NONE
                }
            }
        }


    }
}