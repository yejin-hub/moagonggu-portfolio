-- Keep existing category IDs and group_buys.category_id values unchanged.
-- Root order: 생활·주방, 뷰티·건강용품, 패션·잡화, 식품·간식,
-- 디지털·문구, 취미·굿즈, 기타 (the existing "other" row).
INSERT INTO categories (id, name, parent_id, sort_order)
SELECT new_root.id, new_root.name, NULL, new_root.sort_order
FROM (VALUES
    ('living-kitchen', '생활·주방', 10),
    ('beauty-health', '뷰티·건강용품', 20),
    ('fashion-accessories', '패션·잡화', 30),
    ('food-snacks', '식품·간식', 40),
    ('digital-stationery', '디지털·문구', 50),
    ('hobby-goods', '취미·굿즈', 60)
) AS new_root(id, name, sort_order)
WHERE NOT EXISTS (
    SELECT 1 FROM categories existing
    WHERE existing.id = new_root.id
       OR (existing.parent_id IS NULL AND existing.name = new_root.name)
)
ON CONFLICT (id) DO NOTHING;

-- Fail instead of silently attaching legacy categories to a conflicting slug.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM (VALUES
            ('living-kitchen', '생활·주방', 10),
            ('beauty-health', '뷰티·건강용품', 20),
            ('fashion-accessories', '패션·잡화', 30),
            ('food-snacks', '식품·간식', 40),
            ('digital-stationery', '디지털·문구', 50),
            ('hobby-goods', '취미·굿즈', 60)
        ) AS expected(id, name, sort_order)
        LEFT JOIN categories actual ON actual.id = expected.id
        WHERE actual.id IS NULL OR actual.name <> expected.name
           OR actual.parent_id IS NOT NULL OR actual.sort_order <> expected.sort_order
    ) THEN
        RAISE EXCEPTION 'V21 category slug or root name conflict';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM categories WHERE id = 'other' AND name = '기타' AND parent_id IS NULL) THEN
        RAISE EXCEPTION 'V21 existing other root is unavailable';
    END IF;
END $$;

UPDATE categories SET sort_order = 70 WHERE id = 'other' AND parent_id IS NULL;

-- Former goods roots become direct children of hobby-goods. Their existing
-- children retain their parent IDs and become the third level.
UPDATE categories SET parent_id = 'hobby-goods'
WHERE id IN ('manga', 'nagano', 'game', 'anime', 'kpop',
             'webtoon-novel', 'vtuber', 'character-doll');
