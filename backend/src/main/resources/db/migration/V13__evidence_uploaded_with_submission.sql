-- Whether a submission screenshot was sent together with marking the referral submitted (TRUE), or was added
-- later to a referral already marked submitted without one (FALSE). An admin rejecting a screenshot sent with the
-- submission hands the referral back to the referrer; rejecting one added later only rejects the screenshot, and
-- the referral stays submitted.
--
-- Existing rows are TRUE: until screenshots became optional, a screenshot could only be stored together with the
-- submission. The default also keeps that meaning for any older application version still writing rows.
ALTER TABLE referral_submission_evidence
  ADD COLUMN uploaded_with_submission BOOLEAN NOT NULL DEFAULT TRUE AFTER uploaded_at;
