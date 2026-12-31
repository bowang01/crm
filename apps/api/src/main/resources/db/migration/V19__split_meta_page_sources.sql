-- Meta lead ads (docs/adr/0013-lead-ad-intake.md): a Page's lead ads run on Facebook and on Instagram, and each
-- platform has its own source. source_id now gets the Facebook leads only; instagram_source_id gets the Instagram
-- leads. A Page whose source took both keeps it for Facebook; its Instagram leads wait until a source is chosen.

ALTER TABLE meta_pages ADD COLUMN instagram_source_id uuid;
ALTER TABLE meta_pages ADD CONSTRAINT fk_meta_pages_instagram_source_id
    FOREIGN KEY (tenant_id, instagram_source_id) REFERENCES lead_sources (tenant_id, id) ON DELETE RESTRICT;
CREATE INDEX ix_meta_pages_instagram_source_id ON meta_pages (tenant_id, instagram_source_id)
    WHERE instagram_source_id IS NOT NULL;

-- The webhook looks a Page up when either source is set
DROP INDEX ix_meta_pages_page_id;
CREATE INDEX ix_meta_pages_page_id ON meta_pages (page_id) WHERE deleted_at IS NULL;

COMMENT ON TABLE meta_pages IS 'A Facebook Page a business connected; its Facebook lead ads go to the pool of source_id, its Instagram lead ads to the pool of instagram_source_id.';
COMMENT ON COLUMN meta_pages.source_id IS 'The platform source whose pool gets the Facebook leads of this Page. Null: they are not taken in.';
COMMENT ON COLUMN meta_pages.instagram_source_id IS 'The platform source whose pool gets the Instagram leads of this Page. Null: they are not taken in.';
