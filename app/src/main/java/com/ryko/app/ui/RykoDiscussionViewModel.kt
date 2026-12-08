package com.ryko.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anisync.android.domain.ForumComment
import com.anisync.android.domain.ForumRepository
import com.anisync.android.domain.ForumThread
import com.anisync.android.domain.Result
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
    val replyTarget: ForumComment? = null,
    val draft: String = "",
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
            val threadResult = forumRepository.getThread(threadId, allowCached = !force)
            when (threadResult) {
                is Result.Error -> _state.update {
                    it.copy(loading = false, error = threadResult.message)
                }
                is Result.Success -> {
                    val commentsResult = forumRepository.getComments(
                        threadId = threadId,
                        page = 1,
                        sort = "ID",
                        allowCached = !force,
                    )
                    when (commentsResult) {
                        is Result.Success -> _state.update {
                            it.copy(
                                loading = false,
                                thread = threadResult.data,
                                comments = commentsResult.data.items,
                                error = null,
                            )
                        }
                        is Result.Error -> _state.update {
                            it.copy(
                                loading = false,
                                thread = threadResult.data,
                                error = commentsResult.message,
                            )
                        }
                    }
                }
            }
        }
    }

    fun setDraft(value: String) = _state.update { it.copy(draft = value) }
    fun beginReply(comment: ForumComment? = null) =
        _state.update { it.copy(replyTarget = comment, draft = "") }
    fun cancelReply() = _state.update { it.copy(replyTarget = null, draft = "") }

    fun submitReply(threadId: Int) {
        val text = _state.value.draft.trim()
        if (text.isEmpty() || _state.value.sending) return
        val parent = _state.value.replyTarget
        viewModelScope.launch {
            _state.update { it.copy(sending = true) }
            val result = if (parent == null) {
                forumRepository.createComment(threadId, text)
            } else {
                forumRepository.replyToComment(threadId, text, parent.id)
            }
            when (result) {
                is Result.Success -> {
                    _state.update { it.copy(sending = false, replyTarget = null, draft = "") }
                    load(threadId, force = true)
                }
                is Result.Error -> _state.update {
                    it.copy(sending = false, error = result.message)
                }
            }
        }
    }

    fun toggleThreadLike(threadId: Int) {
        viewModelScope.launch {
            when (forumRepository.toggleLikeThread(threadId)) {
                is Result.Success -> load(threadId, force = true)
                is Result.Error -> Unit
            }
        }
    }

    fun toggleCommentLike(threadId: Int, commentId: Int) {
        viewModelScope.launch {
            when (forumRepository.toggleLikeComment(commentId)) {
                is Result.Success -> load(threadId, force = true)
                is Result.Error -> Unit
            }
        }
    }
}
