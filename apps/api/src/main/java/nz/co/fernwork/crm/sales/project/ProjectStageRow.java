package nz.co.fernwork.crm.sales.project;

import java.util.UUID;

/** A project status as the board selects it. */
record ProjectStageRow(UUID id, String name, String color, boolean completed) {}
