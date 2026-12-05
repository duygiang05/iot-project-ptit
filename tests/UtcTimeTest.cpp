#include "UtcTime.h"
#include <assert.h>
#include <iostream>

int main() {
  assert(parseUtcSeconds("2026-12-05T08:05:05Z") == 1796457905LL);
  assert(parseUtcSeconds("2026-12-05T08:05:05.123456789Z") == 1796457905LL);
  assert(parseUtcSeconds("2024-02-29T00:00:00Z") > 0);
  assert(parseUtcSeconds("2026-02-29T00:00:00Z") == 0);
  assert(parseUtcSeconds("2026-12-05T08:05:05.badZ") == 0);
  assert(parseUtcSeconds("2026-12-05T08:05:05+00:00") == 0);
  std::cout << "UtcTime: Instant seconds/fractions/leap date/invalid input PASS\n";
}
