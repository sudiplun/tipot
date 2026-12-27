use std::time::{SystemTime, UNIX_EPOCH};

#[repr(C)]
struct LocalTime {
    tm_sec: i32,
    tm_min: i32,
    tm_hour: i32,
    tm_mday: i32,
    tm_mon: i32,
    tm_year: i32,
    tm_wday: i32,
    tm_yday: i32,
    tm_isdst: i32,
    tm_gmtoff: i64,
    tm_zone: *const i8,
}

#[cfg(unix)]
unsafe extern "C" {
    fn localtime_r(timep: *const i64, result: *mut LocalTime) -> *mut LocalTime;
}

#[cfg(windows)]
unsafe extern "C" {
    fn _localtime64_s(result: *mut LocalTime, timep: *const i64) -> i32;
}

#[cfg(unix)]
fn local_time(seconds: i64) -> Option<LocalTime> {
    let mut time: LocalTime = unsafe { std::mem::zeroed() };
    let result = unsafe { localtime_r(&seconds, &mut time) };
    (!result.is_null()).then_some(time)
}

#[cfg(windows)]
fn local_time(seconds: i64) -> Option<LocalTime> {
    let mut time: LocalTime = unsafe { std::mem::zeroed() };
    let error = unsafe { _localtime64_s(&mut time, &seconds) };
    (error == 0).then_some(time)
}

const WEEKDAYS: [&str; 7] = [
    "Sunday",
    "Monday",
    "Tuesday",
    "Wednesday",
    "Thursday",
    "Friday",
    "Saturday",
];

const MONTHS: [&str; 12] = [
    "January",
    "February",
    "March",
    "April",
    "May",
    "June",
    "July",
    "August",
    "September",
    "October",
    "November",
    "December",
];

struct Parts {
    year: i64,
    month: i64,
    day: i64,
    hour: i64,
    minute: i64,
}

pub fn now_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|elapsed| elapsed.as_millis() as i64)
        .unwrap_or(0)
}

fn local_parts(ms: i64) -> Parts {
    let Some(time) = local_time(ms.div_euclid(1000)) else {
        return Parts {
            year: 1970,
            month: 1,
            day: 1,
            hour: 0,
            minute: 0,
        };
    };
    Parts {
        year: i64::from(time.tm_year) + 1900,
        month: i64::from(time.tm_mon) + 1,
        day: i64::from(time.tm_mday),
        hour: i64::from(time.tm_hour),
        minute: i64::from(time.tm_min),
    }
}

pub fn days_from_civil(year: i64, month: i64, day: i64) -> i64 {
    let y = year - i64::from(month <= 2);
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = y - era * 400;
    let mp = month + if month > 2 { -3 } else { 9 };
    let doy = (153 * mp + 2) / 5 + day - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    era * 146_097 + doe - 719_468
}

pub fn day_number(ms: i64) -> i64 {
    let parts = local_parts(ms);
    days_from_civil(parts.year, parts.month, parts.day)
}

pub fn year_month(ms: i64) -> (i64, i64) {
    let parts = local_parts(ms);
    (parts.year, parts.month)
}

pub fn shift_month(year: i64, month: i64, delta: i64) -> (i64, i64) {
    let index = year * 12 + month - 1 + delta;
    (index.div_euclid(12), index.rem_euclid(12) + 1)
}

pub fn days_in_month(year: i64, month: i64) -> i64 {
    let (next_year, next_month) = shift_month(year, month, 1);
    days_from_civil(next_year, next_month, 1) - days_from_civil(year, month, 1)
}

pub fn weekday_index(days: i64) -> i64 {
    (days + 4).rem_euclid(7)
}

pub fn month_title(year: i64, month: i64) -> String {
    format!("{} {year}", MONTHS[(month - 1) as usize])
}

pub fn day_title(ms: i64) -> String {
    let days = day_number(ms);
    let diff = day_number(now_ms()) - days;
    if diff == 0 {
        return "Today".to_string();
    }
    if diff == 1 {
        return "Yesterday".to_string();
    }
    if (2..=6).contains(&diff) {
        return WEEKDAYS[weekday_index(days) as usize].to_string();
    }
    let parts = local_parts(ms);
    format!(
        "{} {}, {}",
        MONTHS[(parts.month - 1) as usize],
        parts.day,
        parts.year
    )
}

pub fn clock(ms: i64, hour24: bool) -> String {
    let parts = local_parts(ms);
    if hour24 {
        return format!("{:02}:{:02}", parts.hour, parts.minute);
    }
    let suffix = if parts.hour < 12 { "AM" } else { "PM" };
    let hour = match parts.hour % 12 {
        0 => 12,
        hour => hour,
    };
    format!("{hour}:{:02} {suffix}", parts.minute)
}

pub fn short_stamp(ms: i64, hour24: bool) -> String {
    let diff = day_number(now_ms()) - day_number(ms);
    if diff <= 0 {
        return clock(ms, hour24);
    }
    if diff == 1 {
        return "Yesterday".to_string();
    }
    let parts = local_parts(ms);
    let month = &MONTHS[(parts.month - 1) as usize][..3];
    if diff < 300 {
        format!("{month} {}", parts.day)
    } else {
        format!("{month} {}, {}", parts.day, parts.year)
    }
}

pub fn ago(ms: i64) -> String {
    if ms <= 0 {
        return "never".to_string();
    }
    let seconds = (now_ms() - ms).max(0) / 1000;
    if seconds < 60 {
        "just now".to_string()
    } else if seconds < 3600 {
        format!("{} min ago", seconds / 60)
    } else if seconds < 86_400 {
        format!("{} h ago", seconds / 3600)
    } else {
        format!("{} d ago", seconds / 86_400)
    }
}

pub fn group_title_for_today() -> String {
    let now = now_ms();
    let parts = local_parts(now);
    format!(
        "{} {:02}, {}",
        MONTHS[(parts.month - 1) as usize],
        parts.day,
        WEEKDAYS[weekday_index(day_number(now)) as usize]
    )
}

#[cfg(test)]
mod tests {
    use super::{days_from_civil, days_in_month, shift_month, weekday_index, year_month};

    #[test]
    fn reads_the_system_calendar() {
        assert_eq!(year_month(1_781_524_800_000), (2026, 6));
    }

    #[test]
    fn counts_days_in_months() {
        assert_eq!(days_in_month(2024, 2), 29);
        assert_eq!(days_in_month(2025, 2), 28);
        assert_eq!(days_in_month(2026, 12), 31);
    }

    #[test]
    fn shifts_months_across_years() {
        assert_eq!(shift_month(2026, 12, 1), (2027, 1));
        assert_eq!(shift_month(2026, 1, -1), (2025, 12));
    }

    #[test]
    fn finds_weekdays() {
        assert_eq!(weekday_index(days_from_civil(1970, 1, 1)), 4);
        assert_eq!(weekday_index(days_from_civil(2026, 12, 26)), 6);
    }
}
