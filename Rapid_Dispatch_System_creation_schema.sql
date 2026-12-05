DROP SCHEMA IF EXISTS `Rapid_Dispatch_System`;

CREATE SCHEMA Rapid_Dispatch_System;

USE Rapid_Dispatch_System;

CREATE TABLE user (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    role ENUM(
        'CITIZEN',
        'OPERATOR',
        'ADMIN'
    ) NOT NULL,
    full_name VARCHAR(100) NOT NULL,
    email VARCHAR(100) NOT NULL UNIQUE KEY,
    password VARCHAR(256) NOT NULL,
    CONSTRAINT chk_email_format CHECK (
        email REGEXP '^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$'
    )
);

CREATE TABLE operator (
    operator_id BIGINT PRIMARY KEY,
    status ENUM(
        'OFF_DUTY',
        "AVAILABLE",
        "BUSY"
    ) NOT NULL DEFAULT "OFF_DUTY",
    FOREIGN KEY (operator_id) REFERENCES user (id) ON DELETE CASCADE,
    INDEX (status)
);

CREATE TABLE citizen (
    citizen_id BIGINT PRIMARY KEY,
    phone_number VARCHAR(100) NOT NULL,
    FOREIGN KEY (citizen_id) REFERENCES user (id) ON DELETE CASCADE
);

CREATE TABLE operator_location (
    operator_id BIGINT PRIMARY KEY,
    location POINT NOT NULL SRID 4326,
    recorded_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (operator_id) REFERENCES operator (operator_id),
    SPATIAL INDEX (location)
);

CREATE TABLE incident (
    incident_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    location POINT NOT NULL SRID 4326,
    description VARCHAR(255),
    severity TINYINT NOT NULL CHECK (severity BETWEEN 1 AND 5),
    status ENUM(
        "PENDING",
        "ASSIGNED",
        "ARRIVED",
        "RESOLVED"
    ) NOT NULL DEFAULT 'PENDING',
    citizen_id BIGINT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    virtual_created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (citizen_id) REFERENCES citizen (citizen_id),
    SPATIAL INDEX (location),
    INDEX (
        status,
        virtual_created_at ASC
    )
);

CREATE TABLE incident_assignment (
    assignment_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    operator_id BIGINT NOT NULL,
    incident_id BIGINT NOT NULL,
    assigned_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    arrived_at TIMESTAMP NULL DEFAULT NULL,
    resolved_at TIMESTAMP NULL DEFAULT NULL,
    active_operator_id BIGINT UNIQUE KEY,
    active_incident_id BIGINT UNIQUE KEY,
    FOREIGN KEY (operator_id) REFERENCES operator (operator_id),
    FOREIGN KEY (incident_id) REFERENCES incident (incident_id),
    INDEX (operator_id)
);

CREATE TABLE incident_assignment_log (
    log_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    operator_id BIGINT,
    incident_id BIGINT,
    status ENUM("FAILED", "SUCCESS"),
    attempted_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    failure_reason VARCHAR(100)
);