package nz.co.fernwork.crm.pool.meta.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** What Facebook sent back to the callback page: the code to exchange and the state the connection started with. */
public record CompleteMetaConnectionRequest(
        @NotBlank @Size(max = 2000) String code,
        @NotBlank @Size(max = 200) String state) {}
