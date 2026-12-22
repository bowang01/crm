import {
  Alert,
  Button,
  Center,
  Group,
  Loader,
  Paper,
  Stack,
  Text,
  Textarea,
  Title,
  UnstyledButton,
} from "@mantine/core";
import { useQueryClient } from "@tanstack/react-query";
import { Star } from "lucide-react";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useParams } from "react-router";
import {
  getGetReviewPageQueryKey,
  useAnswerReview,
  useGetReviewPage,
} from "../api/generated/endpoints/public-review-controller/public-review-controller";
import type { PublicReviewResponse } from "../api/generated/model";
import { ApiError } from "../api/http";

/** The page a customer opens from the link of a review request (docs/adr/0010): stars and a comment. */
export function PublicReviewPage() {
  const { t } = useTranslation();
  const { token = "" } = useParams();
  const page = useGetReviewPage(token, { query: { retry: false, gcTime: 0 } });

  return (
    <Center mih="100vh" bg="gray.0" p="md" style={{ alignItems: "flex-start" }}>
      <Paper withBorder p="xl" w="100%" maw={520}>
        {page.isPending ? (
          <Loader size="sm" aria-label={t("common.loading")} />
        ) : page.isError ? (
          <Alert color="yellow">
            {t(
              page.error instanceof ApiError && page.error.status === 429
                ? "publicQuote.tooMany"
                : "publicReview.notFound",
            )}
          </Alert>
        ) : (
          <ReviewView token={token} page={page.data} />
        )}
      </Paper>
    </Center>
  );
}

function ReviewView({ token, page }: { token: string; page: PublicReviewResponse }) {
  const { t } = useTranslation();
  return (
    <Stack>
      <Title order={2}>{t("publicReview.title")}</Title>
      <Text size="sm">
        {t("publicReview.intro", { business: page.businessName, project: page.projectName })}
      </Text>
      {page.answered ? (
        <Alert color="teal" role="status">
          {t("publicReview.thanks")}
        </Alert>
      ) : (
        <ReviewForm token={token} />
      )}
    </Stack>
  );
}

function ReviewForm({ token }: { token: string }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const [rating, setRating] = useState(0);
  const [comment, setComment] = useState("");
  const [missing, setMissing] = useState(false);
  const answer = useAnswerReview({
    mutation: {
      onSuccess: (page) => {
        queryClient.setQueryData(getGetReviewPageQueryKey(token), page);
      },
    },
  });
  const submit = () => {
    if (rating < 1) {
      setMissing(true);
      return;
    }
    const text = comment.trim();
    answer.mutate({ token, data: { rating, ...(text ? { comment: text } : {}) } });
  };

  return (
    <Stack>
      <div>
        <Text size="sm" fw={500} id="review-stars">
          {t("publicReview.stars")}
        </Text>
        <Group gap={4} role="radiogroup" aria-labelledby="review-stars">
          {[1, 2, 3, 4, 5].map((value) => (
            <UnstyledButton
              key={value}
              role="radio"
              aria-checked={rating === value}
              aria-label={t("publicReview.star", { count: value })}
              onClick={() => {
                setRating(value);
                setMissing(false);
              }}
            >
              <Star
                size={32}
                fill={value <= rating ? "var(--mantine-color-yellow-5)" : "none"}
                color="var(--mantine-color-yellow-6)"
              />
            </UnstyledButton>
          ))}
        </Group>
        {missing && (
          <Text size="xs" c="red">
            {t("publicReview.ratingRequired")}
          </Text>
        )}
      </div>
      <Textarea
        label={t("publicReview.comment")}
        value={comment}
        maxLength={2000}
        autosize
        minRows={3}
        onChange={(event) => {
          setComment(event.currentTarget.value);
        }}
      />
      {answer.isError && (
        <Alert
          color={answer.error instanceof ApiError && answer.error.status === 409 ? "yellow" : "red"}
        >
          {t(
            answer.error instanceof ApiError && answer.error.status === 409
              ? "publicReview.answeredBefore"
              : "errors.INTERNAL_ERROR",
          )}
        </Alert>
      )}
      <Button loading={answer.isPending} onClick={submit}>
        {t("publicReview.send")}
      </Button>
    </Stack>
  );
}
