import { Input } from "@mantine/core";
import { RichTextEditor, type RichTextEditorLabels } from "@mantine/tiptap";
import type { Editor } from "@tiptap/react";
import type { TFunction } from "i18next";
import { useTranslation } from "react-i18next";

const COLORS = [
  "#25262b",
  "#868e96",
  "#fa5252",
  "#e64980",
  "#7950f2",
  "#228be6",
  "#12b886",
  "#fab005",
];

/** The texts of the controls this editor shows, so none stays in Mantine's built-in English. */
function editorLabels(t: TFunction): Partial<RichTextEditorLabels> {
  return {
    boldControlLabel: t("emailEditor.bold"),
    italicControlLabel: t("emailEditor.italic"),
    underlineControlLabel: t("emailEditor.underline"),
    strikeControlLabel: t("emailEditor.strike"),
    clearFormattingControlLabel: t("emailEditor.clearFormatting"),
    linkControlLabel: t("emailEditor.link"),
    unlinkControlLabel: t("emailEditor.unlink"),
    bulletListControlLabel: t("emailEditor.bulletList"),
    orderedListControlLabel: t("emailEditor.orderedList"),
    alignLeftControlLabel: t("emailEditor.alignLeft"),
    alignCenterControlLabel: t("emailEditor.alignCenter"),
    alignRightControlLabel: t("emailEditor.alignRight"),
    colorPickerControlLabel: t("emailEditor.colorPicker"),
    unsetColorControlLabel: t("emailEditor.unsetColor"),
    colorControlLabel: (color) => t("emailEditor.color", { color }),
    undoControlLabel: t("emailEditor.undo"),
    redoControlLabel: t("emailEditor.redo"),
    linkEditorInputLabel: t("emailEditor.linkInput"),
    linkEditorInputPlaceholder: t("emailEditor.linkPlaceholder"),
    linkEditorExternalLink: t("emailEditor.linkExternal"),
    linkEditorInternalLink: t("emailEditor.linkInternal"),
    linkEditorSave: t("emailEditor.linkSave"),
    colorPickerCancel: t("emailEditor.pickerCancel"),
    colorPickerClear: t("emailEditor.pickerClear"),
    colorPickerColorPicker: t("emailEditor.pickerColorPicker"),
    colorPickerPalette: t("emailEditor.pickerPalette"),
    colorPickerSave: t("emailEditor.pickerSave"),
    colorPickerColorLabel: (color) => t("emailEditor.pickerColor", { color }),
  };
}

export function EmailEditor(props: {
  editor: Editor | null;
  label?: string;
  error?: string | undefined;
  required?: boolean;
  minHeight?: number;
}) {
  const { t } = useTranslation();
  return (
    <Input.Wrapper
      {...(props.label !== undefined ? { label: props.label } : {})}
      {...(props.error !== undefined ? { error: props.error } : {})}
      {...(props.required ? { withAsterisk: true } : {})}
    >
      <RichTextEditor editor={props.editor} labels={editorLabels(t)}>
        <RichTextEditor.Toolbar>
          <RichTextEditor.ControlsGroup>
            <RichTextEditor.Bold />
            <RichTextEditor.Italic />
            <RichTextEditor.Underline />
            <RichTextEditor.Strikethrough />
            <RichTextEditor.ClearFormatting />
          </RichTextEditor.ControlsGroup>
          <RichTextEditor.ControlsGroup>
            <RichTextEditor.BulletList />
            <RichTextEditor.OrderedList />
          </RichTextEditor.ControlsGroup>
          <RichTextEditor.ControlsGroup>
            <RichTextEditor.Link />
            <RichTextEditor.Unlink />
          </RichTextEditor.ControlsGroup>
          <RichTextEditor.ControlsGroup>
            <RichTextEditor.AlignLeft />
            <RichTextEditor.AlignCenter />
            <RichTextEditor.AlignRight />
          </RichTextEditor.ControlsGroup>
          <RichTextEditor.ColorPicker colors={COLORS} />
          <RichTextEditor.UnsetColor />
          <RichTextEditor.ControlsGroup>
            <RichTextEditor.Undo />
            <RichTextEditor.Redo />
          </RichTextEditor.ControlsGroup>
        </RichTextEditor.Toolbar>
        <RichTextEditor.Content style={{ minHeight: props.minHeight ?? 160 }} />
      </RichTextEditor>
    </Input.Wrapper>
  );
}
