package com.app.notificationservice.device.infrastructure.controller;

import java.util.UUID;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.app.notificationservice.device.application.commands.RegisterDeviceCommand;
import com.app.notificationservice.device.application.commands.UnregisterDeviceCommand;
import com.app.notificationservice.device.application.usecase.RegisterDeviceUseCase;
import com.app.notificationservice.device.application.usecase.UnregisterDeviceUseCase;
import com.app.notificationservice.device.infrastructure.dto.RegisterDeviceRequest;
import com.app.notificationservice.device.infrastructure.dto.RegisterDeviceResponse;
import com.app.notificationservice.device.infrastructure.dto.UnregisterDeviceRequest;
import com.app.notificationservice.shared.infrastructure.security.SecurityUtils;

@RestController
@RequestMapping("/api/notifications/devices")
@RequiredArgsConstructor
public class DeviceController {

    private final RegisterDeviceUseCase registerDeviceUseCase;
    private final UnregisterDeviceUseCase unregisterDeviceUseCase;
    private final SecurityUtils securityUtils;

    @PutMapping
    public ResponseEntity<RegisterDeviceResponse> registerDevice(@Valid @RequestBody RegisterDeviceRequest request) {
        var command = new RegisterDeviceCommand(currentUserId(), request.token(), request.platform().toDomain());

        var deviceId = registerDeviceUseCase.register(command);
        return ResponseEntity.ok(new RegisterDeviceResponse(deviceId));
    }

    @DeleteMapping
    public ResponseEntity<Void> unregisterDevice(@Valid @RequestBody UnregisterDeviceRequest request) {
        unregisterDeviceUseCase.unregister(new UnregisterDeviceCommand(currentUserId(), request.token()));
        return ResponseEntity.noContent().build();
    }

    private UUID currentUserId() {
        var currentUserId = securityUtils.getUserId();
        if (currentUserId == null) {
            throw new AuthenticationCredentialsNotFoundException("JWT subject claim is missing or invalid");
        }
        return currentUserId;
    }
}
