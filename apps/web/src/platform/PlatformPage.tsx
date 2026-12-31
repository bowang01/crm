import { Alert, Badge, Box, Button, Container, Group, Stack, Text, TextInput } from "@mantine/core";
import { useDebouncedValue } from "@mantine/hooks";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Building2, Plus, Search } from "lucide-react";
import { DataTable } from "mantine-datatable";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { Link, Navigate } from "react-router";
import {
  getListTenantsQueryKey,
  useChangeStatus,
  useListTenants,
  useNewSetupLink,
} from "../api/generated/endpoints/platform-controller/platform-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import {
  ChangeTenantStatusRequestStatus,
  type PlatformTenantResponse,
  type PlatformTenantResponseStatus,
} from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { SignOutButton } from "../session/SignOutButton";
import { useFormatDate } from "../shared/format";
import { BrandHeader } from "../shared/ui/BrandHeader";
import { PageHeader } from "../shared/ui/PageHeader";
import { OpenBusinessModal } from "./OpenBusinessModal";
import { SetupLinkModal } from "./SetupLinkModal";

const PAGE_SIZE = 20;

const STATUS_COLOR: Record<PlatformTenantResponseStatus, string> = {
  TRIAL: "yellow",
  ACTIVE: "green",
  SUSPENDED: "gray",
};

/** The platform area (docs/adr/0017): the businesses on the CRM, opened and suspended by a platform admin. */
export function PlatformPage() {
  const { t } = useTranslation();
  const session = useGetSession();
  const formatDate = useFormatDate();
  const queryClient = useQueryClient();
  const [search, setSearch] = useState("");
  const [q] = useDebouncedValue(search.trim(), 300);
  const [page, setPage] = useState(1);
  const [openModal, setOpenModal] = useState(false);
  const [setupToken, setSetupToken] = useState<string | undefined>();
  const isPlatformAdmin = session.data?.user.platformAdmin === true;

  const tenants = useListTenants(
    { q: q === "" ? undefined : q, page, pageSize: PAGE_SIZE },
    { query: { enabled: isPlatformAdmin } },
  );
  const changeStatus = useChangeStatus({
    mutation: {
      onSuccess: () => {
        void queryClient.invalidateQueries({ queryKey: getListTenantsQueryKey() });
        notifications.show({ message: t("common.saved") });
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const newLink = useNewSetupLink({
    mutation: {
      onSuccess: (result) => {
        setSetupToken(result.setupToken);
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });

  if (!isPlatformAdmin) {
    return <Navigate to="/" replace />;
  }

  const setStatus = (tenant: PlatformTenantResponse, status: ChangeTenantStatusRequestStatus) => {
    changeStatus.mutate({ id: tenant.id, data: { status } });
  };
  const confirmSuspend = (tenant: PlatformTenantResponse) => {
    modals.openConfirmModal({
      title: t("platform.suspendTitle", { name: tenant.name }),
      children: <Text size="sm">{t("platform.suspendText")}</Text>,
      labels: { confirm: t("platform.suspend"), cancel: t("common.cancel") },
      confirmProps: { color: "red" },
      onConfirm: () => {
        setStatus(tenant, ChangeTenantStatusRequestStatus.SUSPENDED);
      },
    });
  };

  return (
    <Box mih="100vh" className="crm-auth-bg" py="lg">
      <Container size="xl">
        <Stack>
          <Group justify="space-between">
            <BrandHeader />
            <Group gap="xs">
              {(session.data?.tenants.length ?? 0) > 0 && (
                <Button
                  component={Link}
                  to="/choose-business"
                  variant="subtle"
                  leftSection={<Building2 size={16} />}
                >
                  {t("platform.toBusinesses")}
                </Button>
              )}
              <SignOutButton />
            </Group>
          </Group>
          <PageHeader
            title={t("platform.title")}
            description={t("platform.intro")}
            actions={
              <Button
                leftSection={<Plus size={16} />}
                onClick={() => {
                  setOpenModal(true);
                }}
              >
                {t("platform.open.button")}
              </Button>
            }
          />
          <TextInput
            maw={360}
            leftSection={<Search size={16} />}
            placeholder={t("platform.search")}
            aria-label={t("platform.search")}
            value={search}
            onChange={(event) => {
              setSearch(event.currentTarget.value);
              setPage(1);
            }}
          />
          {tenants.isError ? (
            <Alert color="red">
              <Group justify="space-between">
                {t(apiErrorKey(tenants.error))}
                <Button size="xs" variant="default" onClick={() => void tenants.refetch()}>
                  {t("common.retry")}
                </Button>
              </Group>
            </Alert>
          ) : (
            <DataTable<PlatformTenantResponse>
              withTableBorder
              borderRadius="lg"
              minHeight={tenants.data?.items.length ? undefined : 180}
              fetching={tenants.isFetching}
              loadingText={t("common.loading")}
              noRecordsText={q === "" ? t("platform.empty") : t("platform.noMatch")}
              records={tenants.data?.items ?? []}
              totalRecords={tenants.data?.total ?? 0}
              recordsPerPage={PAGE_SIZE}
              page={page}
              onPageChange={setPage}
              columns={[
                {
                  accessor: "name",
                  title: t("common.name"),
                  render: (tenant) => (
                    <div>
                      <Text fw={600} size="sm">
                        {tenant.name}
                      </Text>
                      <Text size="xs" c="dimmed">
                        {tenant.timeZone}
                      </Text>
                    </div>
                  ),
                },
                {
                  accessor: "status",
                  title: t("common.status"),
                  render: (tenant) => (
                    <Badge color={STATUS_COLOR[tenant.status]} variant="light">
                      {t(`platform.status.${tenant.status}`)}
                    </Badge>
                  ),
                },
                {
                  accessor: "admins",
                  title: t("platform.admins"),
                  render: (tenant) => (
                    <Stack gap={4}>
                      {tenant.admins.map((admin) => (
                        <Group key={admin.userId} gap="xs" wrap="nowrap">
                          <div>
                            <Text size="sm">{admin.name}</Text>
                            <Text size="xs" c="dimmed">
                              {admin.email}
                            </Text>
                          </div>
                          {!admin.passwordSet && (
                            <Button
                              size="compact-xs"
                              variant="light"
                              loading={
                                newLink.isPending &&
                                newLink.variables.id === tenant.id &&
                                newLink.variables.userId === admin.userId
                              }
                              onClick={() => {
                                newLink.mutate({ id: tenant.id, userId: admin.userId });
                              }}
                            >
                              {t("platform.newLink")}
                            </Button>
                          )}
                        </Group>
                      ))}
                    </Stack>
                  ),
                },
                { accessor: "activeMembers", title: t("platform.members"), textAlign: "right" },
                {
                  accessor: "createdAt",
                  title: t("platform.created"),
                  render: (tenant) => formatDate(tenant.createdAt),
                },
                {
                  accessor: "actions",
                  title: "",
                  textAlign: "right",
                  render: (tenant) => {
                    const busy = changeStatus.isPending && changeStatus.variables.id === tenant.id;
                    return (
                      <Group gap="xs" justify="flex-end" wrap="nowrap">
                        {tenant.status === "TRIAL" && (
                          <Button
                            size="compact-sm"
                            variant="default"
                            disabled={busy}
                            onClick={() => {
                              setStatus(tenant, ChangeTenantStatusRequestStatus.ACTIVE);
                            }}
                          >
                            {t("platform.activate")}
                          </Button>
                        )}
                        {tenant.status === "SUSPENDED" ? (
                          <Button
                            size="compact-sm"
                            variant="default"
                            disabled={busy}
                            onClick={() => {
                              setStatus(tenant, ChangeTenantStatusRequestStatus.ACTIVE);
                            }}
                          >
                            {t("platform.reactivate")}
                          </Button>
                        ) : (
                          <Button
                            size="compact-sm"
                            variant="subtle"
                            color="red"
                            disabled={busy}
                            onClick={() => {
                              confirmSuspend(tenant);
                            }}
                          >
                            {t("platform.suspend")}
                          </Button>
                        )}
                      </Group>
                    );
                  },
                },
              ]}
            />
          )}
        </Stack>
      </Container>
      <OpenBusinessModal
        opened={openModal}
        onClose={() => {
          setOpenModal(false);
        }}
        onOpened={setSetupToken}
      />
      <SetupLinkModal
        token={setupToken}
        onClose={() => {
          setSetupToken(undefined);
          // The token is not kept anywhere once the link is closed
          newLink.reset();
        }}
      />
    </Box>
  );
}
