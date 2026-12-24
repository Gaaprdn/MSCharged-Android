#ifdef __cplusplus
#include <math.h>
#define __fpclassifyf(x) (__builtin_isnan(x) ? 1 : 0)
#endif
