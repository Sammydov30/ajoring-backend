package com.ajoring.api.settings;

import com.ajoring.api.settings.dto.AppSettingResponse;
import com.ajoring.api.settings.dto.SettingFlags;
import com.ajoring.api.settings.dto.UpdateSettingRequest;
import com.ajoring.api.shared.security.AuthPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Runtime settings. Admins list and change them; any authenticated user can
 * read the small non-sensitive flag subset the apps need to shape their UI.
 * Authorisation is enforced on the service.
 */
@RestController
@RequestMapping("/api/v1/settings")
@Tag(name = "Settings")
@SecurityRequirement(name = "bearerAuth")
public class SettingsController {

    private final SettingsService settingsService;

    public SettingsController(SettingsService settingsService) {
        this.settingsService = settingsService;
    }

    @GetMapping
    @Operation(summary = "List all runtime settings (ADMIN/AUDITOR)")
    public List<AppSettingResponse> all() {
        return settingsService.all();
    }

    @PutMapping("/{key}")
    @Operation(summary = "Update a runtime setting (ADMIN)")
    public AppSettingResponse update(@AuthenticationPrincipal AuthPrincipal caller,
                                     @PathVariable String key,
                                     @Valid @RequestBody UpdateSettingRequest request) {
        return settingsService.update(caller, key, request.value());
    }

    @GetMapping("/flags")
    @Operation(summary = "Non-sensitive settings the apps use to shape their UI (any authenticated user)")
    public SettingFlags flags() {
        return settingsService.flags();
    }
}
