package com.app.notificationservice;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Architecture rule, like PushProviderIsolationTest: Azure SDK types stay in the storage adapter
 * ({@code shared/infrastructure/azure}); the rest of the service signs URLs through the
 * {@code MediaReadUrlSigner} port. Reads the constant pool of every compiled main class.
 */
class AzureStorageIsolationTest {

    private static final String AZURE_PACKAGE = "com/app/notificationservice/shared/infrastructure/azure/";
    private static final String AZURE_SDK = "com/azure/";

    @Test
    void shouldReferenceTheAzureSdkOnlyFromTheStorageAdapterPackage() {
        var classes = mainClasses();

        var offenders = classes.stream()
                .filter(path -> !relative(path).startsWith(AZURE_PACKAGE))
                .filter(AzureStorageIsolationTest::referencesAzure)
                .map(AzureStorageIsolationTest::relative)
                .toList();

        assertThat(offenders).as("main classes outside %s referencing %s", AZURE_PACKAGE, AZURE_SDK).isEmpty();
        assertThat(classes).as("the check sees the adapter itself (it does reference the SDK)")
                .anyMatch(path -> relative(path).startsWith(AZURE_PACKAGE) && referencesAzure(path));
    }

    private static List<Path> mainClasses() {
        try (Stream<Path> paths = Files.walk(mainClassesRoot())) {
            return paths.filter(path -> path.toString().endsWith(".class")).toList();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static boolean referencesAzure(Path classFile) {
        try {
            return new String(Files.readAllBytes(classFile), StandardCharsets.ISO_8859_1).contains(AZURE_SDK);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static String relative(Path classFile) {
        return mainClassesRoot().relativize(classFile).toString().replace('\\', '/');
    }

    private static Path mainClassesRoot() {
        try {
            return Path.of(NotificationServiceApplication.class.getProtectionDomain().getCodeSource().getLocation()
                    .toURI());
        } catch (URISyntaxException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
