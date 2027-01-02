package mihon.domain.translate.interactor

import dev.zacsweers.metro.Inject
import mihon.domain.translate.repository.TapToTranslateRepository

@Inject
class SetTapToTranslate(
    private val repository: TapToTranslateRepository,
) {

    suspend fun await(mangaId: Long, isEnabled: Boolean) {
        repository.setEnabled(mangaId, isEnabled)
    }
}
