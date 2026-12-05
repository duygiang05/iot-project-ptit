#pragma once
#include <stdint.h>
#include <stdio.h>
#include <string.h>

// Parses the subset emitted by Java Instant: YYYY-MM-DDTHH:MM:SS[.digits]Z.
// Does not depend on the ESP32 timezone or on nonportable timegm().
inline int64_t parseUtcSeconds(const char* value) {
  if (!value) return 0;
  const size_t length = strlen(value);
  if (length < 20 || length > 30 || value[length - 1] != 'Z') return 0;
  if (length == 20) { if (value[19] != 'Z') return 0; }
  else {
    if (value[19] != '.' || length < 22) return 0;
    for (size_t i = 20; i + 1 < length; ++i)
      if (value[i] < '0' || value[i] > '9') return 0;
  }
  int year, month, day, hour, minute, second;
  if (sscanf(value, "%4d-%2d-%2dT%2d:%2d:%2d", &year, &month, &day,
             &hour, &minute, &second) != 6 || year < 2020 || month < 1 || month > 12 ||
      day < 1 || hour > 23 || minute > 59 || second > 59) return 0;
  const int daysInMonth[] = {31, 28 + ((year % 4 == 0 && year % 100 != 0) ||
                                      year % 400 == 0), 31, 30, 31, 30,
                             31, 31, 30, 31, 30, 31};
  if (day > daysInMonth[month - 1]) return 0;
  year -= month <= 2;
  const int era = year / 400;
  const unsigned yoe = static_cast<unsigned>(year - era * 400);
  const unsigned mp = static_cast<unsigned>(month + (month > 2 ? -3 : 9));
  const unsigned doy = (153 * mp + 2) / 5 + static_cast<unsigned>(day) - 1;
  const unsigned doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
  const int64_t days = era * 146097LL + doe - 719468LL;
  return days * 86400 + hour * 3600 + minute * 60 + second;
}
