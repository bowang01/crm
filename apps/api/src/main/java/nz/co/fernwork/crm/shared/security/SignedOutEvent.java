package nz.co.fernwork.crm.shared.security;

import java.util.UUID;

/** Published when a user signs out, so what stays open for them (the live inbox streams) can be closed. */
public record SignedOutEvent(UUID userId) {}
