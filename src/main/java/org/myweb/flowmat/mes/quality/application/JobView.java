package org.myweb.flowmat.mes.quality.application;

/** What quality shows of a job. {@code targetItemId}: what it makes. */
record JobView(String jobId, String projectId, int jobNo, String targetItemId, String routingRevisionId) {
}
