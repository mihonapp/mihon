package com.ryko.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anisync.android.domain.ForumComment
import com.anisync.android.domain.ForumRepository
import com.anisync.android.domain.ForumThread
import com.anisync.android.domain.Result
import com.anisync.android.domain.UserSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RykoDiscussionUiState(
    val loading: Boolean = true,
    val thread: ForumThread? = null,
    val comments: List<ForumComment> = emptyList(),
    val error: String? = null,
    val sending: Boolean = false,
    val loadingMore: Boolean = false,
    val hasNextPage: Boolean = false,
    val page: Int = 1,
    val sort: String = "ID_DESC",
    val viewerId: Int? = null,
    val replyTarget: ForumComment? = null,
    val editingComment: ForumComment? = null,
    val draft: String = "",
    val likesTitle: String? = null,
    val likes: List<UserSummary> = emptyList(),
    val likesLoading: Boolean = false,
    val pendingDelete: ForumComment? = null,
)

@HiltViewModel
class RykoDiscussionViewModel @Inject constructor(
    private val forumRepository: ForumRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(RykoDiscussionUiState())
    val state = _state.asStateFlow()
    private var loadedThreadId: Int? = null

    fun load(threadId: Int, force: Boolean = false) {
        if (!force && loadedThreadId == threadId && _state.value.thread != null) return
        loadedThreadId = threadId
        viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            val viewerId = runCatching { forumRepository.getViewerId() }.getOrNull()
            val threadResult = forumRepository.getThread(threadId, allowCached = !force)
            when (threadResult) {
                is Result.Error -> _state.update { it.copy(loading = false, viewerId = viewerId, error = threadResult.message) }
                is Result.Success -> {
                    val sort = _state.value.sort
                    when (val page = forumRepository.getComments(threadId, page = 1, sort = sort, allowCached = !force)) {
                        is Result.Success -> _state.update {
                            it.copy(
                                loading = false,
                                thread = threadResult.data,
                                comments = page.data.items,
                                hasNextPage = page.data.hasNextPage,
                                page = page.data.currentPage,
                                viewerId = viewerId,
                                error = null,
                            )
                        }
                        is Result.Error -> _state.update {
                            it.copy(loading = false, thread = threadResult.data, viewerId = viewerId, error = page.message)
                        }
                    }
                }
            }
        }
    }

    fun changeSort(threadId: Int, sort: String) {
        if (_state.value.sort == sort) return
        _state.update { it.copy(sort = sort, comments = emptyList(), page = 1, hasNextPage = false) }
        load(threadId, force = true)
    }

    fun loadMore(threadId: Int) {
        val current = _state.value
        if (current.loading || current.loadingMore || !current.hasNextPage) return
        viewModelScope.launch {
            _state.update { it.copy(loadingMore = true, error = null) }
            when (val result = forumRepository.getComments(
                threadId = threadId,
                page = current.page + 1,
                sort = current.sort,
                allowCached = false,
            )) {
                is Result.Success -> _state.update {
                    it.copy(
                        loadingMore = false,
                        comments = it.comments + result.data.items,
                        hasNextPage = result.data.hasNextPage,
                        page = result.data.currentPage,
                    )
                }
                is Result.Error -> _state.update { it.copy(loadingMore = false, error = result.message) }
            }
        }
    }

    fun setDraft(value: String) = _state.update { it.copy(draft = value) }
    fun beginReply(comment: ForumComment? = null) =
        _state.update { it.copy(replyTarget = comment, editingComment = null, draft = "") }
    fun beginEdit(comment: ForumComment) =
        _state.update { it.copy(editingComment = comment, replyTarget = null, draft = comment.bodyMarkdown ?: comment.body) }
    fun cancelComposer() =
        _state.update { it.copy(replyTarget = null, editingComment = null, draft = "") }

    fun submitReply(threadId: Int) {
        val current = _state.value
        val text = current.draft.trim()
        if (text.isEmpty() || current.sending) return
        val parent = current.replyTarget
        val editing = current.editingComment
        viewModelScope.launch {
            _state.update { it.copy(sending = true, error = null) }
            val result = when {
                editing != null && editing.id == parent?.id -> Result.Error("Invalid edit target")
                editing != null && parent != null -> Result.Error("Cannot edit and reply at the same time")
                editing != null && editing.id == -1 -> Result.Error("Invalid comment")
                editing != null && editing.id != -1 -> {
                    // The repository uses the same mutation for create and update.
                    forumRepository.createComment(threadId, text, id = editing.id)
                }
                parent == null -> forumRepository.createComment(threadId, text)
                else -> forumRepository.replyToComment(threadId, text, parent.id)
            }
            when (result) {
                is Result.Success -> {
                    _state.update { it.copy(sending = false, replyTarget = null, editingComment = null, draft = "") }
                    load(threadId, force = true)
                }
                is Result.Error -> _state.update { it.copy(sending = false, error = result.message) }
            }
        }
    }

    fun requestDelete(comment: ForumComment) = _state.update { it.copy(pendingDelete = comment) }
    fun cancelDelete() = _state.update { it.copy(pendingDelete = null) }
    fun confirmDelete(threadId: Int) {
        val comment = _state.value.pendingDelete ?: return
        viewModelScope.launch {
            _state.update { it.copy(pendingDelete = null, error = null) }
            when (val result = forumRepository.deleteComment(comment.id)) {
                is Result.Success -> load(threadId, force = true)
                is Result.Error -> _state.update { it.copy(error = result.message) }
            }
        }
    }

    fun showThreadLikes(threadId: Int) = loadLikes("Liked this discussion") {
        forumRepository.getThreadLikes(threadId)
    }
    fun showCommentLikes(commentId: Int) = loadLikes("Liked this reply") {
        forumRepository.getThreadCommentLikes(commentId)
    }
    private fun loadLikes(title: String, request: suspend () -> Result<List<UserSummary>>) {
        viewModelScope.launch {
            _state.update { it.copy(likesTitle = title, likes = emptyList(), likesLoading = true) }
            when (val result = request()) {
                is Result.Success -> _state.update { it.copy(likes = result.data, likesLoading = false) }
                is Result.Error -> _state.update { it.copy(likesTitle = result.message, likesLoading = false) }
            }
        }
    }
    fun dismissLikes() = _state.update { it.copy(likesTitle = null, likes = emptyList(), likesLoading = false) }

    fun toggleThreadLike(threadId: Int) {
        viewModelScope.launch {
            when (val result = forumRepository.toggleLikeThread(threadId)) {
                is Result.Success -> load(threadId, force = true)
                is Result.Error -> _state.update { it.copy(error = result.message) }
            }
        }
    }

    fun toggleCommentLike(threadId: Int, commentId: Int) {
        viewModelScope.launch {
            when (val result = forumRepository.toggleLikeComment(commentId)) {
                is Result.Success -> load(threadId, force = true)
                is Result.Error -> _state.update { it.copy(error = result.message) }
            }
        }
    }
}
