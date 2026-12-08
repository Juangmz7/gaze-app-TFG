package com.app.notificationservice.push.infrastructure.fcm;

import com.google.firebase.internal.AbstractPlatformErrorHandler;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.AndroidNotification;
import com.google.firebase.messaging.ApnsConfig;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.Notification;
import com.google.firebase.messaging.internal.MessagingServiceErrorResponse;
import com.google.firebase.messaging.internal.MessagingServiceResponse;
import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

import static org.assertj.core.api.Assertions.assertThat;

class FcmRuntimeHintsTest {

    private final RuntimeHints hints = new RuntimeHints();

    @Test
    void shouldRegisterTheJsonModelsOfTheFcmRequestResponseAndErrors() {
        new FcmRuntimeHints().registerHints(hints, getClass().getClassLoader());

        for (var type : new Class<?>[] {Message.class, Notification.class, AndroidConfig.class,
                AndroidNotification.class, ApnsConfig.class, MessagingServiceResponse.class,
                MessagingServiceErrorResponse.class, AbstractPlatformErrorHandler.PlatformErrorResponse.class,
                AbstractPlatformErrorHandler.PlatformError.class}) {
            assertThat(RuntimeHintsPredicates.reflection().onType(type)
                    .withMemberCategories(MemberCategory.ACCESS_DECLARED_FIELDS,
                            MemberCategory.INVOKE_DECLARED_CONSTRUCTORS))
                    .as(type.getName())
                    .accepts(hints);
        }
    }

    @Test
    void shouldRegisterTheSdkVersionResourceReadBySdkUtils() {
        new FcmRuntimeHints().registerHints(hints, getClass().getClassLoader());

        assertThat(getClass().getClassLoader().getResource(FcmRuntimeHints.SDK_VERSION_RESOURCE)).isNotNull();
        assertThat(RuntimeHintsPredicates.resource().forResource(FcmRuntimeHints.SDK_VERSION_RESOURCE))
                .accepts(hints);
    }

    @Test
    void shouldNotRegisterClassesWithoutJsonFields() {
        new FcmRuntimeHints().registerHints(hints, getClass().getClassLoader());

        assertThat(RuntimeHintsPredicates.reflection().onType(FirebaseMessaging.class)).rejects(hints);
    }
}
