package com.lifepilot.core.jobs;

/** Runs one type of job. A job can run more than once, so every step must be safe to repeat. */
public interface JobHandler {

    String type();

    void handle(Job job);
}
