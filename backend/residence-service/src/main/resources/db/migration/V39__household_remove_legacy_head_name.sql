-- QA/dev volumes created before the household single-source-of-truth migration
-- can still have the denormalized head_name column. The application derives
-- headName from household_member.is_head, so the legacy NOT NULL column must
-- not block a valid household create request.
ALTER TABLE residence.household DROP COLUMN IF EXISTS head_name;
