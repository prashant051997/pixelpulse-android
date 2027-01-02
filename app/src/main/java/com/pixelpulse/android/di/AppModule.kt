package com.pixelpulse.android.di

import android.content.Context
import com.pixelpulse.android.automation.AutomationEngine
import com.pixelpulse.android.core.events.EventRouter
import com.pixelpulse.android.core.registry.FeatureFlagRepository
import com.pixelpulse.android.core.registry.InMemoryFeatureFlagRepository
import com.pixelpulse.android.intelligence.AndroidKeystoreApiKeyStore
import com.pixelpulse.android.intelligence.ApiKeyStore
import com.pixelpulse.android.intelligence.CloudConsentManager
import com.pixelpulse.android.intelligence.GeminiCloudProvider
import com.pixelpulse.android.intelligence.IntelligenceRouter
import com.pixelpulse.android.intelligence.LocalIntelligenceProvider
import com.pixelpulse.android.intelligence.MlKitGeminiNanoProvider
import com.pixelpulse.android.intelligence.MlKitGeminiNanoSummarizer
import com.pixelpulse.android.intelligence.OnDeviceSummarizationEngine
import com.pixelpulse.android.intelligence.OptionalGeminiCloudProvider
import com.pixelpulse.android.island.ActiveMediaSessionMonitor
import com.pixelpulse.android.island.AppearancePreferencesStore
import com.pixelpulse.android.island.DataStoreAppearancePreferencesStore
import com.pixelpulse.android.island.DataStoreNotificationPreferencesStore
import com.pixelpulse.android.island.NotificationIntelligenceRepository
import com.pixelpulse.android.island.NotificationPreferencesStore
import com.pixelpulse.android.island.OverlayController
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideFeatureFlagRepository(): FeatureFlagRepository =
        InMemoryFeatureFlagRepository()

    @Provides
    @Singleton
    fun provideEventRouter(): EventRouter = EventRouter()

    @Provides
    @Singleton
    fun provideAutomationEngine(): AutomationEngine = AutomationEngine()

    @Provides
    @Singleton
    fun provideOnDeviceSummarizationEngine(
        @ApplicationContext context: Context
    ): OnDeviceSummarizationEngine = MlKitGeminiNanoSummarizer(context)

    @Provides
    @Singleton
    fun provideLocalIntelligenceProvider(
        summarizationEngine: OnDeviceSummarizationEngine
    ): LocalIntelligenceProvider = MlKitGeminiNanoProvider(summarizationEngine)

    @Provides
    @Singleton
    fun provideApiKeyStore(
        @ApplicationContext context: Context
    ): ApiKeyStore = AndroidKeystoreApiKeyStore(context)

    @Provides
    @Singleton
    fun provideGeminiCloudProvider(
        apiKeyStore: ApiKeyStore
    ): GeminiCloudProvider = OptionalGeminiCloudProvider(apiKeyStore)

    @Provides
    @Singleton
    fun provideCloudConsentManager(): CloudConsentManager = CloudConsentManager()

    @Provides
    @Singleton
    fun provideIntelligenceRouter(
        localProvider: LocalIntelligenceProvider,
        cloudProvider: GeminiCloudProvider,
        consentManager: CloudConsentManager
    ): IntelligenceRouter = IntelligenceRouter(
        localProvider = localProvider,
        cloudProvider = cloudProvider,
        consentManager = consentManager
    )

    @Provides
    @Singleton
    fun provideOverlayController(
        @ApplicationContext context: Context
    ): OverlayController = OverlayController(context)

    @Provides
    @Singleton
    fun provideAppearancePreferencesStore(
        @ApplicationContext context: Context
    ): AppearancePreferencesStore = DataStoreAppearancePreferencesStore(context)

    @Provides
    @Singleton
    fun provideNotificationPreferencesStore(
        @ApplicationContext context: Context
    ): NotificationPreferencesStore = DataStoreNotificationPreferencesStore(context)

    @Provides
    @Singleton
    fun provideNotificationIntelligenceRepository(
        @ApplicationContext context: Context,
        eventRouter: EventRouter,
        summarizationEngine: OnDeviceSummarizationEngine,
        preferencesStore: NotificationPreferencesStore
    ): NotificationIntelligenceRepository = NotificationIntelligenceRepository(
        context = context,
        eventRouter = eventRouter,
        summarizationEngine = summarizationEngine,
        preferencesStore = preferencesStore
    )

    @Provides
    @Singleton
    fun provideActiveMediaSessionMonitor(
        @ApplicationContext context: Context,
        eventRouter: EventRouter
    ): ActiveMediaSessionMonitor = ActiveMediaSessionMonitor(
        context = context,
        eventRouter = eventRouter
    )
}
