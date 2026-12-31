import { Button, Checkbox, Group, Modal, Stack, Text, Textarea } from "@mantine/core";
import { notifications } from "@mantine/notifications";
import { useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { useTranslation } from "react-i18next";
import { useNavigate } from "react-router";
import { useHandOverCustomer } from "../api/generated/endpoints/customer-controller/customer-controller";
import type { CustomerResponse } from "../api/generated/model";
import { apiErrorKey } from "../api/http";
import { refreshWork } from "../work/workCache";
import { forgetCustomer, replaceCustomer } from "./customerCache";
import { MemberSelect } from "./MemberSelect";
import { useMaySeeCustomer } from "./useShowCustomer";

/**
 * Gives the customer to another member within the role's "hand over to" reach. An Enquiry only customer
 * gets its first owner this way; the open leads of the old owner on it can move along. When the member can no longer see it, they go back to the list.
 */
export function HandOverModal(props: { customer: CustomerResponse; onClose: () => void }) {
  const { t } = useTranslation();
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const maySee = useMaySeeCustomer();
  const [toUserId, setToUserId] = useState<string | null>(null);
  const [moveOpenLeads, setMoveOpenLeads] = useState(true);
  const [note, setNote] = useState("");
  const handOver = useHandOverCustomer({
    mutation: {
      onSuccess: (customer) => {
        props.onClose();
        void refreshWork(queryClient);
        notifications.show({
          color: "green",
          message: t("customer.handedOverTo", { name: customer.owner?.name ?? "" }),
        });
        if (maySee(customer)) {
          void replaceCustomer(queryClient, customer);
        } else {
          void navigate("/customers");
          void forgetCustomer(queryClient, customer.id);
        }
      },
      onError: (error) => {
        notifications.show({ color: "red", message: t(apiErrorKey(error)) });
      },
    },
  });
  const sameOwner = toUserId !== null && toUserId === props.customer.owner?.id;

  return (
    <Modal
      opened
      onClose={props.onClose}
      title={t("customer.handOverTitle", { name: props.customer.name })}
    >
      <form
        onSubmit={(event) => {
          event.preventDefault();
          if (toUserId !== null && !sameOwner) {
            handOver.mutate({
              id: props.customer.id,
              data: {
                toUserId,
                note: note.trim() || undefined,
                moveOpenLeads: props.customer.owner !== undefined && moveOpenLeads,
                version: props.customer.version,
              },
            });
          }
        }}
      >
        <Stack>
          <Text size="sm" c="dimmed">
            {props.customer.owner
              ? t("customer.handOverText", { name: props.customer.owner.name })
              : t("customer.handOverEnquiryText")}
          </Text>
          <MemberSelect
            label={t("customer.handOverTo")}
            placeholder={t("customer.chooseMember")}
            reach="HAND_OVER"
            value={toUserId}
            onChange={setToUserId}
            meLabel={(name) => t("customer.me", { name })}
          />
          {props.customer.owner && (
            <Checkbox
              label={t("customer.moveOpenLeads", { name: props.customer.owner.name })}
              checked={moveOpenLeads}
              onChange={(event) => {
                setMoveOpenLeads(event.currentTarget.checked);
              }}
            />
          )}
          <Textarea
            label={t("common.handOverNote")}
            description={t("common.handOverNoteHint")}
            autosize
            minRows={2}
            maxLength={2000}
            value={note}
            onChange={(event) => {
              setNote(event.currentTarget.value);
            }}
          />
          {sameOwner && (
            <Text size="sm" c="red">
              {t("customer.alreadyOwner")}
            </Text>
          )}
          <Group justify="flex-end">
            <Button variant="default" onClick={props.onClose}>
              {t("common.cancel")}
            </Button>
            <Button
              type="submit"
              loading={handOver.isPending}
              disabled={toUserId === null || sameOwner}
            >
              {t("customer.handOver")}
            </Button>
          </Group>
        </Stack>
      </form>
    </Modal>
  );
}
