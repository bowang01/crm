import { Link } from "@mantine/tiptap";
import Image from "@tiptap/extension-image";
import TextAlign from "@tiptap/extension-text-align";
import { Color, TextStyle } from "@tiptap/extension-text-style";
import { type Editor, useEditor } from "@tiptap/react";
import StarterKit from "@tiptap/starter-kit";

/**
 * The editor of an email (docs/adr/0018): only what the server keeps after cleaning, so what the member sees
 * is what is sent: bold, italic, underline, strike, lists, links, alignment, colour and pictures.
 */
export function useEmailEditor(options: {
  content: string;
  label: string;
  onChange?: (html: string) => void;
}): Editor | null {
  return useEditor({
    shouldRerenderOnTransaction: true,
    extensions: [
      StarterKit.configure({
        link: false,
        heading: false,
        blockquote: false,
        code: false,
        codeBlock: false,
        horizontalRule: false,
      }),
      Link.configure({ openOnClick: false }),
      TextStyle,
      Color,
      TextAlign.configure({ types: ["paragraph"] }),
      Image,
    ],
    content: options.content,
    editorProps: { attributes: { "aria-label": options.label } },
    onUpdate: ({ editor }) => {
      options.onChange?.(editor.getHTML());
    },
  });
}
