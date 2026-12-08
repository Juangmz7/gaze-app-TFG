package com.app.notificationservice.push.infrastructure.fcm;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.google.api.client.util.Key;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.util.ClassUtils;

/**
 * The Firebase Admin SDK writes the FCM request and reads the responses / errors with google-http-client,
 * which reflects on the {@code @Key} fields of its model classes ({@code Message}, {@code AndroidConfig},
 * {@code MessagingServiceResponse}, {@code PlatformErrorResponse}, ...). firebase-admin ships no
 * reachability metadata (google-http-client and google-auth-library do), so every class of these packages
 * with a {@code @Key} field is registered, found at build time so an SDK upgrade cannot miss a new one.
 * <p>
 * {@code SdkUtils} also reads the SDK version from the {@value #SDK_VERSION_RESOURCE} classpath resource in
 * its static initializer (the {@code X-Firebase-Client} header of every FCM request): without it in the
 * image, the first send fails with {@code ExceptionInInitializerError} and every later one with
 * {@code NoClassDefFoundError}.
 */
class FcmRuntimeHints implements RuntimeHintsRegistrar {

    static final String SDK_VERSION_RESOURCE = "admin_sdk.properties";

    static final List<String> JSON_MODEL_PACKAGES = List.of(
            "com/google/firebase/messaging",
            "com/google/firebase/messaging/internal",
            "com/google/firebase/internal"
    );

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        hints.resources().registerPattern(SDK_VERSION_RESOURCE);
        for (var type : jsonModelClasses(classLoader)) {
            hints.reflection().registerType(type,
                    MemberCategory.ACCESS_DECLARED_FIELDS, MemberCategory.INVOKE_DECLARED_CONSTRUCTORS);
        }
    }

    static List<Class<?>> jsonModelClasses(ClassLoader classLoader) {
        var resolver = new PathMatchingResourcePatternResolver(classLoader);
        var metadataReaderFactory = new CachingMetadataReaderFactory(resolver);
        var types = new ArrayList<Class<?>>();
        for (var jsonModelPackage : JSON_MODEL_PACKAGES) {
            try {
                for (var resource : resolver.getResources(String.format("classpath*:%s/*.class", jsonModelPackage))) {
                    var className = metadataReaderFactory.getMetadataReader(resource).getClassMetadata().getClassName();
                    loadIfJsonModel(className, classLoader, types);
                }
            } catch (IOException exception) {
                throw new IllegalStateException(String.format("Cannot scan %s for FCM JSON models", jsonModelPackage),
                        exception);
            }
        }
        return types;
    }

    private static void loadIfJsonModel(String className, ClassLoader classLoader, List<Class<?>> types) {
        try {
            var type = ClassUtils.forName(className, classLoader);
            if (Arrays.stream(type.getDeclaredFields()).anyMatch(field -> field.isAnnotationPresent(Key.class))) {
                types.add(type);
            }
        } catch (ClassNotFoundException | LinkageError ignored) {
            // a class of an SDK feature whose optional dependency is excluded: never used by FCM sends
        }
    }
}
