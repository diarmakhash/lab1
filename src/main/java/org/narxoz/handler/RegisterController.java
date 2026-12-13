package org.narxoz.handler;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.narxoz.config.AccountService;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Open to everyone (it is how an account starts). It can only create a REQUESTER. */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth")
public class RegisterController {
    private final AccountService accounts;

    public RegisterController(AccountService accounts) {
        this.accounts = accounts;
    }

    @PostMapping(path = "/register", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an account (always a REQUESTER)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Account created",
                    content = @Content(schema = @Schema(implementation = RegisterResponse.class))),
            @ApiResponse(responseCode = "400", description = "VALIDATION: username or password does not fit the rules",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "409", description = "USERNAME_TAKEN: this username already exists",
                    content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    public RegisterResponse register(@Valid @RequestBody RegisterRequest body) {
        accounts.register(body.username(), body.password());
        return new RegisterResponse(body.username(), AccountService.ROLE);
    }
}
