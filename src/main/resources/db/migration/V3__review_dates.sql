-- Give the seeded reviews a spread of dates so the review list reads like a real shelf.
UPDATE reviews SET created_at = now() - interval '150 days' WHERE id IN (1, 6, 10);
UPDATE reviews SET created_at = now() - interval '96 days' WHERE id IN (2, 7, 11);
UPDATE reviews SET created_at = now() - interval '61 days' WHERE id IN (3, 8, 12);
UPDATE reviews SET created_at = now() - interval '28 days' WHERE id IN (4, 9, 13);
UPDATE reviews SET created_at = now() - interval '9 days' WHERE id IN (5, 14, 15, 16);
