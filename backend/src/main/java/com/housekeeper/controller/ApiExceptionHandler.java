package com.housekeeper.controller;

import com.housekeeper.services.ResourceNotFoundException;
import com.housekeeper.services.AssistantService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(com.housekeeper.services.UserService.InvalidPassword.class)
    ProblemDetail invalidPassword() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid current or replacement password");
    }

    @ExceptionHandler(com.housekeeper.services.UserService.ProtectedAccount.class)
    ProblemDetail protectedAccount() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Protected account");
    }

    @ExceptionHandler(com.housekeeper.services.UserService.UsernameTaken.class)
    ProblemDetail usernameTaken() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Username taken");
    }
    // Avoid logging rejected passwords or API keys in validation exceptions.
    @ExceptionHandler({MethodArgumentNotValidException.class,
            org.springframework.web.method.annotation.HandlerMethodValidationException.class,
            jakarta.validation.ConstraintViolationException.class,
            com.housekeeper.services.ModelCatalog.InvalidModel.class})
    ProblemDetail invalidInput() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid input");
    }

    @ExceptionHandler(AssistantService.SelectionChanged.class)
    ProblemDetail changed() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Model selection changed");
    }

    @ExceptionHandler(AssistantService.MissingKey.class)
    ProblemDetail missingKey() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, "API key required");
    }

    @ExceptionHandler(AssistantService.ContextOverflow.class)
    ProblemDetail overflow() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.PAYLOAD_TOO_LARGE, "Context limit exceeded");
    }

    @ExceptionHandler(AssistantService.KeyRejected.class)
    ProblemDetail keyRejected() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, "Provider rejected key or model access");
    }

    @ExceptionHandler(AssistantService.ProviderLimit.class)
    ProblemDetail providerLimit() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, "Provider quota or rate limit reached");
    }

    @ExceptionHandler(AssistantService.ModelUnavailable.class)
    ProblemDetail unavailable() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Provider model unavailable");
    }

    @ExceptionHandler(AssistantService.ProviderFailure.class)
    ProblemDetail upstream() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY, "AI provider unavailable");
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail notFound() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Resource not found");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail conflict() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Resource conflict");
    }
}
