package org.myweb.flowmat.mes.worktime;

/**
 * The part of a stretch of time that counts.
 *
 * @param seconds what falls into shifts, or all of it on dates whose shifts are not known
 * @param byClock some or all of it was counted by the clock for want of shifts
 */
public record CountedTime(long seconds, boolean byClock) {
}
