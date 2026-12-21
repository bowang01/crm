package nz.co.fernwork.crm.campaigns.campaign.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record UnsubscribeRequest(@NotNull UUID token) {}
