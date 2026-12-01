CREATE TABLE user_report_presets (
    owner text NOT NULL,
    name varchar(120) NOT NULL,
    definition text NOT NULL,
    PRIMARY KEY (owner, name)
);
