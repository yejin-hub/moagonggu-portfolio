-- Stable extensible category identifiers; existing groups remain unclassified.
CREATE TABLE categories (
    id VARCHAR(80) PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    parent_id VARCHAR(80) REFERENCES categories(id),
    sort_order INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT ck_category_parent CHECK (parent_id IS NULL OR parent_id <> id)
);
CREATE INDEX ix_categories_parent ON categories(parent_id);
INSERT INTO categories(id,name,parent_id,sort_order) VALUES
('manga','만화',NULL,10),('nagano','나가노 작품',NULL,20),('game','게임',NULL,30),
('anime','애니메이션',NULL,40),('kpop','K-POP',NULL,50),('webtoon-novel','웹툰·웹소설',NULL,60),
('vtuber','버튜버',NULL,70),('character-doll','캐릭터·인형',NULL,80),('other','기타',NULL,90);
INSERT INTO categories(id,name,parent_id,sort_order) VALUES
('manga-one-piece','원피스','manga',11),('manga-naruto','나루토','manga',12),('manga-bleach','블리치','manga',13),('manga-other','기타','manga',19),
('nagano-chiikawa','먼작귀(치이카와)','nagano',21),('nagano-joke-bear','농담곰','nagano',22),('nagano-other','기타','nagano',29),
('game-pokemon','포켓몬','game',31),('game-genshin','원신','game',32),('game-nintendo','닌텐도 관련','game',33),('game-other','기타','game',39),
('anime-demon-slayer','귀멸의 칼날','anime',41),('anime-jujutsu','주술회전','anime',42),('anime-conan','명탐정 코난','anime',43),('anime-other','기타','anime',49),
('kpop-boy','남자 아이돌','kpop',51),('kpop-girl','여자 아이돌','kpop',52),('kpop-other','기타','kpop',59);
ALTER TABLE group_buys ADD COLUMN category_id VARCHAR(80) REFERENCES categories(id);
CREATE INDEX ix_group_buys_category ON group_buys(category_id);
