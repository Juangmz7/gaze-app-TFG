package com.app.notificationservice.shared.infrastructure.azure.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.app.notificationservice.shared.application.media.MediaReadUrlSigner;
import com.app.notificationservice.shared.infrastructure.azure.sas.AccountKeyBlobSasSigner;
import com.app.notificationservice.shared.infrastructure.azure.sas.BlobSasSigner;
import com.app.notificationservice.shared.infrastructure.azure.sas.UserDelegationBlobSasSigner;

import static com.app.notificationservice.shared.testutil.AzureStorageTestConstants.ACCOUNT_KEY;
import static com.app.notificationservice.shared.testutil.AzureStorageTestConstants.AZURITE_ACCOUNT_URL;
import static com.app.notificationservice.shared.testutil.AzureStorageTestConstants.CLOUD_ACCOUNT_URL;
import static com.app.notificationservice.shared.testutil.AzureStorageTestConstants.CONTAINER;
import static com.app.notificationservice.shared.testutil.AzureStorageTestConstants.queryParameters;
import static org.assertj.core.api.Assertions.assertThat;

/** The bean wiring of each environment, without any network call (building the clients makes none). */
class AzureStorageConfigTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(AzureStorageConfig.class)
            .withPropertyValues("azure.storage.container=" + CONTAINER);

    @Test
    void shouldSignWithAzuritesAccountKeyLocally() {
        contextRunner
                .withPropertyValues("azure.storage.account-url=" + AZURITE_ACCOUNT_URL,
                        "azure.storage.use-account-key=true", "azure.storage.account-key=" + ACCOUNT_KEY)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(BlobSasSigner.class)).isInstanceOf(AccountKeyBlobSasSigner.class);
                    var signed = context.getBean(MediaReadUrlSigner.class)
                            .signReadUrl(AZURITE_ACCOUNT_URL + "/" + CONTAINER + "/posts/p/thumbnail.jpg");
                    assertThat(queryParameters(signed)).containsEntry("sp", "r").containsKey("sig");
                });
    }

    @Test
    void shouldUseUserDelegationKeysInTheCloudWithoutCallingAzureAtStartup() {
        contextRunner
                .withPropertyValues("azure.storage.account-url=" + CLOUD_ACCOUNT_URL)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(BlobSasSigner.class)).isInstanceOf(UserDelegationBlobSasSigner.class);
                    assertThat(context.getBean(MediaReadUrlSigner.class).signReadUrl(null)).isNull();
                });
    }

    @Test
    void shouldRefuseTheAccountKeyOutsideAzurite() {
        contextRunner
                .withPropertyValues("azure.storage.account-url=" + CLOUD_ACCOUNT_URL,
                        "azure.storage.use-account-key=true", "azure.storage.account-key=" + ACCOUNT_KEY)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void shouldRequireTheAccountKeyWhenAskedToSignWithIt() {
        contextRunner
                .withPropertyValues("azure.storage.account-url=" + AZURITE_ACCOUNT_URL,
                        "azure.storage.use-account-key=true")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void shouldRequireTheAccountUrlAndARangedWindow() {
        contextRunner.run(context -> assertThat(context).hasFailed());
        contextRunner
                .withPropertyValues("azure.storage.account-url=" + CLOUD_ACCOUNT_URL,
                        "azure.storage.read-sas-window=PT30S")
                .run(context -> assertThat(context).hasFailed());
    }
}
