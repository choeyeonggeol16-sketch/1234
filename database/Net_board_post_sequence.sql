-- Apply after board_posts has been created. Run with board writers stopped.
CREATE TABLE IF NOT EXISTS `board_post_sequence` (
  `board_id` smallint unsigned NOT NULL,
  `last_id` int NOT NULL,
  PRIMARY KEY (`board_id`)
) ENGINE=InnoDB;

INSERT INTO `board_post_sequence` (`board_id`, `last_id`)
SELECT `board_id`, GREATEST(MAX(`id`), 0) FROM `board_posts` GROUP BY `board_id`
ON DUPLICATE KEY UPDATE `last_id`=GREATEST(`last_id`, VALUES(`last_id`));
