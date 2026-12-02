package com.app.notificationservice.push.infrastructure.fcm;

import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;

/** The only network call of the adapter, behind an interface so the mapping is tested without FCM. */
interface FcmGateway {

    /** Sends one message and returns the FCM message id. */
    String send(Message message) throws FirebaseMessagingException;
}
