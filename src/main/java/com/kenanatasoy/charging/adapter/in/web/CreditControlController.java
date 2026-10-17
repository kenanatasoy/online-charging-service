package com.kenanatasoy.charging.adapter.in.web;

import com.kenanatasoy.charging.application.port.in.CreditControlUseCase;
import com.kenanatasoy.charging.application.port.in.CreditControlUseCase.Grant;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** REST facade over the credit-control use case (stand-in for a Diameter Gy/Ro interface). */
@RestController
@RequestMapping("/api/v1/sessions")
public class CreditControlController {

    private final CreditControlUseCase useCase;

    public CreditControlController(CreditControlUseCase useCase) {
        this.useCase = useCase;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Grant initial(@Valid @RequestBody InitialRequest request) {
        return useCase.initial(request.sessionId(), request.accountId(), request.requestedUnits());
    }

    @PutMapping("/{sessionId}")
    public Grant update(@PathVariable String sessionId, @Valid @RequestBody UpdateRequest request) {
        return useCase.update(sessionId, request.usedUnits(), request.requestedUnits());
    }

    @PostMapping("/{sessionId}/terminate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void terminate(@PathVariable String sessionId, @Valid @RequestBody TerminateRequest request) {
        useCase.terminate(sessionId, request.usedUnits());
    }

    public record InitialRequest(@NotBlank String sessionId, @NotBlank String accountId, @Positive long requestedUnits) {}
    public record UpdateRequest(@PositiveOrZero long usedUnits, @Positive long requestedUnits) {}
    public record TerminateRequest(@PositiveOrZero long usedUnits) {}
}
