import {
  Alert,
  Anchor,
  Badge,
  Box,
  Button,
  Card,
  Container,
  Group,
  List,
  SimpleGrid,
  Stack,
  Text,
  ThemeIcon,
  Title,
} from "@mantine/core";
import { useQueryClient } from "@tanstack/react-query";
import {
  ArrowRight,
  BadgeCheck,
  CalendarDays,
  ClipboardCheck,
  FileText,
  Inbox,
  Mail,
  Megaphone,
  Receipt,
  ShieldCheck,
  Users,
  type LucideIcon,
} from "lucide-react";
import { useTranslation } from "react-i18next";
import { Link, useNavigate } from "react-router";
import { useDemo, useEnterDemo } from "../api/generated/endpoints/auth-controller/auth-controller";
import { DemoSignInRequestRole } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { startNewSession } from "../session/sessionCache";
import { SUPPORT_EMAIL, accountRequestLink } from "../shared/contact/accountRequest";

const FLOW = ["enquiry", "lead", "quote", "won", "project", "invoice"] as const;

const FEATURES: { key: FeatureKey; icon: LucideIcon }[] = [
  { key: "pool", icon: Inbox },
  { key: "quotes", icon: FileText },
  { key: "projects", icon: ClipboardCheck },
  { key: "inbox", icon: Mail },
  { key: "calendar", icon: CalendarDays },
  { key: "invoices", icon: Receipt },
  { key: "campaigns", icon: Megaphone },
  { key: "teams", icon: Users },
];

type FeatureKey =
  "pool" | "quotes" | "projects" | "inbox" | "calendar" | "invoices" | "campaigns" | "teams";

const ROLES = [
  DemoSignInRequestRole.ADMIN,
  DemoSignInRequestRole.MANAGER,
  DemoSignInRequestRole.SALES_REP,
];

/**
 * The page a visitor without a session sees at "/" (docs/adr/0024): what the CRM does, a way to sign in and, when
 * the server offers it, a way into the demo business as one of three roles.
 */
export function LandingPage() {
  const { t } = useTranslation();
  const demo = useDemo({ query: { retry: false, staleTime: Infinity } });
  const demoEnabled = demo.data?.enabled === true;

  return (
    <Box className="crm-auth-bg" mih="100vh">
      <Container size="lg" py="md">
        <Group justify="space-between">
          <Group gap={10}>
            <div className="crm-brand-mark" aria-hidden>
              {t("app.mark")}
            </div>
            <Text fw={600} fz={18}>
              {t("app.name")}
            </Text>
          </Group>
          <Group gap="sm">
            {demoEnabled && (
              <Button component="a" href="#demo" variant="subtle">
                {t("landing.tryDemo")}
              </Button>
            )}
            <Button component={Link} to="/sign-in" variant="default">
              {t("landing.signIn")}
            </Button>
          </Group>
        </Group>
      </Container>

      <Container size="lg" py={64}>
        <SimpleGrid cols={{ base: 1, md: 2 }} spacing={48} style={{ alignItems: "center" }}>
          <Stack gap="lg">
            <Title order={1} fz={{ base: 36, md: 48 }} lh={1.1}>
              {t("landing.hero.title")}
            </Title>
            <Text fz="xl" c="dimmed">
              {t("landing.hero.subtitle")}
            </Text>
            <Group>
              {demoEnabled && (
                <Button
                  component="a"
                  href="#demo"
                  size="md"
                  rightSection={<ArrowRight size={18} />}
                >
                  {t("landing.tryDemo")}
                </Button>
              )}
              <Button
                component={Link}
                to="/sign-in"
                size="md"
                variant={demoEnabled ? "default" : "filled"}
              >
                {t("landing.signIn")}
              </Button>
            </Group>
            {demoEnabled && (
              <Text size="sm" c="dimmed">
                {t("landing.hero.note")}
              </Text>
            )}
          </Stack>
          <PipelinePreview />
        </SimpleGrid>
      </Container>

      <Container size="lg" pb={64}>
        <Title order={2} ta="center" mb="xl">
          {t("landing.flow.title")}
        </Title>
        <Group justify="center" gap="xs">
          {FLOW.map((step, index) => (
            <Group key={step} gap="xs">
              <Badge size="xl" variant="light" radius="xl">
                {t(`landing.flow.${step}`)}
              </Badge>
              {index < FLOW.length - 1 && (
                <ArrowRight size={18} aria-hidden color="var(--mantine-color-dimmed)" />
              )}
            </Group>
          ))}
        </Group>
      </Container>

      <Container size="lg" pb={64}>
        <Title order={2} ta="center" mb="xl">
          {t("landing.features.title")}
        </Title>
        <SimpleGrid cols={{ base: 1, sm: 2, md: 4 }} spacing="lg">
          {FEATURES.map(({ key, icon: Icon }) => (
            <Card key={key} padding="lg">
              <ThemeIcon variant="light" size={40} radius="md" mb="md">
                <Icon size={20} />
              </ThemeIcon>
              <Text fw={600} mb={4}>
                {t(`landing.features.${key}.title`)}
              </Text>
              <Text size="sm" c="dimmed">
                {t(`landing.features.${key}.text`)}
              </Text>
            </Card>
          ))}
        </SimpleGrid>
      </Container>

      <Container size="md" pb={64}>
        <Card padding="xl">
          <Title order={3} mb="md">
            {t("landing.nz.title")}
          </Title>
          <List
            spacing="sm"
            icon={
              <ThemeIcon variant="light" size={24} radius="xl">
                <BadgeCheck size={14} />
              </ThemeIcon>
            }
          >
            <List.Item>{t("landing.nz.gst")}</List.Item>
            <List.Item>{t("landing.nz.privacy")}</List.Item>
            <List.Item>{t("landing.nz.local")}</List.Item>
          </List>
        </Card>
      </Container>

      {demoEnabled && <DemoSection />}

      <OwnAccountSection />

      <Container size="lg" py="xl">
        <Text size="sm" c="dimmed" ta="center">
          {t("landing.footer", { year: new Date().getFullYear() })} ·{" "}
          <Anchor href={`mailto:${SUPPORT_EMAIL}`} c="dimmed" size="sm">
            {SUPPORT_EMAIL}
          </Anchor>
        </Text>
      </Container>
    </Box>
  );
}

/** How a business gets an account of its own: by email, as there is no sign-up. */
function OwnAccountSection() {
  const { t } = useTranslation();
  return (
    <Container size="md" pb={64}>
      <Card padding="xl">
        <Stack align="center" gap="sm">
          <ThemeIcon variant="light" size={48} radius="md">
            <Mail size={24} />
          </ThemeIcon>
          <Title order={2} ta="center">
            {t("landing.ownAccount.title")}
          </Title>
          <Text c="dimmed" ta="center" maw={520}>
            {t("landing.ownAccount.text")}
          </Text>
          <Button
            component="a"
            href={accountRequestLink(t("contact.accountSubject"))}
            size="md"
            leftSection={<Mail size={18} />}
            mt="xs"
          >
            {t("landing.ownAccount.button", { email: SUPPORT_EMAIL })}
          </Button>
        </Stack>
      </Card>
    </Container>
  );
}

/** A still picture of the lead board made of plain cards, so the hero shows what the app looks like. */
function PipelinePreview() {
  const { t } = useTranslation();
  const rows = [
    {
      job: t("landing.preview.kitchen"),
      stage: t("landing.preview.quoteSent"),
      amount: 24800,
      color: "indigo",
    },
    {
      job: t("landing.preview.deck"),
      stage: t("landing.preview.won"),
      amount: 12350,
      color: "green",
    },
    {
      job: t("landing.preview.bathroom"),
      stage: t("landing.preview.siteVisit"),
      amount: 18900,
      color: "orange",
    },
  ];
  const money = new Intl.NumberFormat("en-NZ", {
    style: "currency",
    currency: "NZD",
    maximumFractionDigits: 0,
  });
  return (
    <Card padding="lg" aria-hidden>
      <Text size="xs" fw={600} c="dimmed" tt="uppercase" mb="md">
        {t("landing.preview.label")}
      </Text>
      <Stack gap="sm">
        {rows.map((row) => (
          <Card key={row.job} withBorder padding="md" radius="md" shadow="none">
            <Group justify="space-between" wrap="nowrap">
              <Stack gap={4}>
                <Text fw={600}>{row.job}</Text>
                <Badge variant="light" color={row.color} w="fit-content">
                  {row.stage}
                </Badge>
              </Stack>
              <Text fw={600} className="crm-figure">
                {money.format(row.amount)}
              </Text>
            </Group>
          </Card>
        ))}
      </Stack>
    </Card>
  );
}

/** The three ways into the demo business; a click signs in as that role and opens the home page. */
function DemoSection() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const enter = useEnterDemo({
    mutation: {
      onSuccess: (session) => {
        startNewSession(queryClient, session);
        void navigate("/", { replace: true });
      },
    },
  });

  return (
    <Container size="lg" pb={64} id="demo">
      <Stack align="center" gap="xs" mb="xl">
        <Title order={2} ta="center">
          {t("landing.demo.title")}
        </Title>
        <Text c="dimmed" ta="center" maw={560}>
          {t("landing.demo.intro")}
        </Text>
      </Stack>
      {enter.isError && (
        <Alert color="red" role="alert" mb="lg">
          {t(apiErrorKey(enter.error))}
        </Alert>
      )}
      <SimpleGrid cols={{ base: 1, sm: 3 }} spacing="lg">
        {ROLES.map((role) => (
          <Card key={role} padding="lg">
            <Stack gap="sm" h="100%">
              <ThemeIcon variant="light" size={40} radius="md">
                {role === DemoSignInRequestRole.ADMIN ? (
                  <ShieldCheck size={20} />
                ) : (
                  <Users size={20} />
                )}
              </ThemeIcon>
              <Text fw={600}>{t(`landing.demo.${role}.name`)}</Text>
              <Text size="sm" c="dimmed" style={{ flexGrow: 1 }}>
                {t(`landing.demo.${role}.text`)}
              </Text>
              <Button
                loading={enter.isPending && enter.variables.data.role === role}
                disabled={enter.isPending}
                onClick={() => {
                  enter.mutate({ data: { role } });
                }}
              >
                {t("landing.demo.enter", { role: t(`landing.demo.${role}.name`) })}
              </Button>
            </Stack>
          </Card>
        ))}
      </SimpleGrid>
      <Text size="sm" c="dimmed" ta="center" mt="lg">
        {t("landing.demo.note")}
      </Text>
    </Container>
  );
}
