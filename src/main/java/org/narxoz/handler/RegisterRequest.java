package org.narxoz.handler;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** JSON body of POST /api/v1/auth/register. There is no role field: every new account is a REQUESTER. */
public record RegisterRequest(
        @Schema(example = "madina", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "must not be blank")
        @Size(min = 3, max = 32, message = "must be 3 to 32 characters")
        @Pattern(regexp = "[a-z0-9_]*", message = "may contain only lowercase letters, digits and underscore")
        String username,

        @Schema(example = "at-least-8-chars", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "must not be blank")
        @Size(min = 8, max = 72, message = "must be 8 to 72 characters")
        String password) {

    @Override
    public String toString() {
        return "RegisterRequest[username=" + username + ", password=***]"; // never in a log line
    }
}
