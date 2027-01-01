import { KeyRound, Network, Users } from "lucide-react";
import { useTranslation } from "react-i18next";
import { Permission } from "../api/generated/model";
import { useIsAdmin, useMay } from "../shared/permissions/useMay";
import { SectionedPage, type PageSection } from "../shared/ui/SectionedPage";
import { MemberSettings } from "../settings/MemberSettings";
import { RoleSettings } from "../settings/RoleSettings";
import { TeamSettings } from "../settings/TeamSettings";

export const TEAM_PATH = "/team";

/** The people of the business: members, teams and roles; opens with "manage members", roles only for admins. */
export function TeamPage() {
  const { t } = useTranslation();
  const may = useMay();
  const isAdmin = useIsAdmin();
  const mayManageMembers = may(Permission.MANAGE_MEMBERS);
  const sections: PageSection[] = [
    ...(mayManageMembers
      ? [
          {
            key: "members",
            label: t("members.title"),
            icon: Users,
            content: <MemberSettings />,
          },
          { key: "teams", label: t("teams.title"), icon: Network, content: <TeamSettings /> },
        ]
      : []),
    ...(isAdmin
      ? [{ key: "roles", label: t("roles.title"), icon: KeyRound, content: <RoleSettings /> }]
      : []),
  ];
  return (
    <SectionedPage
      title={t("team.title")}
      basePath={TEAM_PATH}
      noAccess={t("team.noAccess")}
      sectionLabel={t("team.section")}
      groups={[{ label: t("team.title"), items: sections }]}
    />
  );
}
