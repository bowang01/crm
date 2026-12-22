import { Alert, Button, Card, Group, Loader, Stack, Text, Title } from "@mantine/core";
import { modals } from "@mantine/modals";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { Star } from "lucide-react";
import { useTranslation } from "react-i18next";
import {
  getGetReviewQueryKey,
  useAskForReview,
  useDeleteReview,
  useGetReview,
} from "../api/generated/endpoints/review-controller/review-controller";
import { useGetSession } from "../api/generated/endpoints/session-controller/session-controller";
import { apiErrorKey } from "../api/http";
import { useFormatDate } from "../shared/format";

/** Where the customer's review of a project stands, and the button that asks for one (docs/adr/0010). */
export function ReviewPanel({ projectId }: { projectId: string }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const formatDate = useFormatDate();
  const review = useGetReview(projectId);
  // A review that was never asked for has no date.
  const reviewDate = review.data?.answeredAt ?? review.data?.requestedAt;
  const isAdmin = useGetSession().data?.currentTenant?.role.admin === true;
  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: getGetReviewQueryKey(projectId) });
  const onError = (error: unknown) => {
    notifications.show({ color: "red", message: t(apiErrorKey(error)) });
  };
  const ask = useAskForReview({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("review.asked") });
        void refresh();
      },
      onError,
    },
  });
  const remove = useDeleteReview({
    mutation: {
      onSuccess: () => {
        notifications.show({ color: "green", message: t("review.deleted") });
        void refresh();
      },
      onError,
    },
  });

  return (
    <Card withBorder radius="md" padding="lg">
      <Stack gap="sm">
        <Title order={4}>{t("review.title")}</Title>
        {review.isPending ? (
          <Loader size="sm" aria-label={t("common.loading")} />
        ) : review.isError ? (
          <Alert color="red">{t(apiErrorKey(review.error))}</Alert>
        ) : (
          <>
            <Text size="sm">
              {t(`review.${review.data.status}`, {
                date: reviewDate === undefined ? "" : formatDate(reviewDate),
              })}
            </Text>
            {review.data.rating !== undefined && (
              <Group gap="xs">
                {[1, 2, 3, 4, 5].map((value) => (
                  <Star
                    key={value}
                    size={18}
                    fill={
                      value <= (review.data.rating ?? 0) ? "var(--mantine-color-yellow-5)" : "none"
                    }
                    color="var(--mantine-color-yellow-6)"
                  />
                ))}
                <Text size="sm">{t("review.stars", { count: review.data.rating })}</Text>
              </Group>
            )}
            {review.data.status === "ANSWERED" && (
              <Text
                size="sm"
                c={review.data.comment ? undefined : "dimmed"}
                style={{ whiteSpace: "pre-wrap" }}
              >
                {review.data.comment ?? t("review.noComment")}
              </Text>
            )}
            {review.data.status !== "ANSWERED" && !review.data.customerHasEmail && (
              <Alert color="yellow">{t("review.noEmail")}</Alert>
            )}
            {review.data.status !== "ANSWERED" && review.data.customerUnsubscribed && (
              <Alert color="yellow">{t("review.unsubscribed")}</Alert>
            )}
            <Group>
              {review.data.status !== "ANSWERED" && (
                <Button
                  size="xs"
                  variant="default"
                  disabled={!review.data.customerHasEmail}
                  loading={ask.isPending}
                  onClick={() => {
                    ask.mutate({ projectId });
                  }}
                >
                  {t(review.data.status === "ASKED" ? "review.askAgain" : "review.ask")}
                </Button>
              )}
              {isAdmin && review.data.status !== "NOT_ASKED" && (
                <Button
                  size="xs"
                  variant="subtle"
                  color="red"
                  loading={remove.isPending}
                  onClick={() => {
                    modals.openConfirmModal({
                      title: t("review.delete"),
                      children: <Text size="sm">{t("review.deleteConfirm")}</Text>,
                      labels: { confirm: t("review.delete"), cancel: t("common.cancel") },
                      confirmProps: { color: "red" },
                      onConfirm: () => {
                        remove.mutate({ projectId });
                      },
                    });
                  }}
                >
                  {t("review.delete")}
                </Button>
              )}
            </Group>
          </>
        )}
      </Stack>
    </Card>
  );
}
