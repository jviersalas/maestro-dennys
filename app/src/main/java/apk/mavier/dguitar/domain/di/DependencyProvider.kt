package apk.mavier.dguitar.domain.di

import apk.mavier.dguitar.domain.repository.ImprovisationRepository
import apk.mavier.dguitar.domain.repository.SettingsRepository
import apk.mavier.dguitar.domain.repository.SongbookRepository
import apk.mavier.dguitar.domain.repository.SoundFontRepository
import apk.mavier.dguitar.domain.repository.StrumPatternRepository
import apk.mavier.dguitar.domain.usecase.BuildGuidedProgressionUseCase
import apk.mavier.dguitar.domain.usecase.BuildHarmonicCircleUseCase
import apk.mavier.dguitar.domain.usecase.BuildCircleOfFifthsUseCase
import apk.mavier.dguitar.domain.usecase.BuildModulationUseCase
import apk.mavier.dguitar.domain.usecase.GetImprovisationStepsUseCase

interface DependencyProvider {
    val settingsRepository: SettingsRepository
    val improvisationRepository: ImprovisationRepository
    val songbookRepository: SongbookRepository
    val strumPatternRepository: StrumPatternRepository
    val harmonicCircleUseCase: BuildHarmonicCircleUseCase
    val circleOfFifthsUseCase: BuildCircleOfFifthsUseCase
    val modulationUseCase: BuildModulationUseCase
    val improvisationStepsUseCase: GetImprovisationStepsUseCase
    val guidedProgressionUseCase: BuildGuidedProgressionUseCase
    val soundFontRepository: SoundFontRepository
}
