package org.narxoz.handler;

import io.swagger.v3.oas.annotations.media.Schema;

/** The new account as the caller sees it: the name and the role. Never a password or a hash. */
public record RegisterResponse(
        @Schema(example = "madina") String username,
        @Schema(example = "REQUESTER") String role) {
}
