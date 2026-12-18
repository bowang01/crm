package nz.co.fernwork.crm.tenancy.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SignInRequest(
        @NotBlank @Email @Size(max = 256) String email,
        @NotBlank @Size(max = 200) String password) {}
