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
 * Architecture rule (no ArchUnit in this service): Firebase / Google client types stay in the FCM adapter.
 * Reads the constant pool of every compiled main class, where any reference to a type (import, field,
 * signature, annotation, fully qualified name) appears as its internal name, e.g. {@code com/google/firebase/...}.
 */
class PushProviderIsolationTest {

    private static final String FCM_PACKAGE = "com/app/notificationservice/push/infrastructure/fcm/";
    private static final List<String> PROVIDER_PACKAGES = List.of(
            "com/google/firebase/", "com/google/auth/", "com/google/api/client/");

    @Test
    void shouldReferenceFirebaseOnlyFromTheFcmAdapterPackage() {
        var classes = mainClasses();

        var offenders = classes.stream()
                .filter(path -> !relative(path).startsWith(FCM_PACKAGE))
                .filter(PushProviderIsolationTest::referencesProvider)
                .map(PushProviderIsolationTest::relative)
                .toList();

        assertThat(offenders).as("main classes outside %s referencing %s", FCM_PACKAGE, PROVIDER_PACKAGES).isEmpty();
        assertThat(classes).as("the check sees the adapter itself (it does reference Firebase)")
                .anyMatch(path -> relative(path).startsWith(FCM_PACKAGE) && referencesProvider(path));
    }

    private static List<Path> mainClasses() {
        try (Stream<Path> paths = Files.walk(mainClassesRoot())) {
            return paths.filter(path -> path.toString().endsWith(".class")).toList();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static boolean referencesProvider(Path classFile) {
        try {
            var content = new String(Files.readAllBytes(classFile), StandardCharsets.ISO_8859_1);
            return PROVIDER_PACKAGES.stream().anyMatch(content::contains);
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
