#if defined(__ANDROID__)
#include "Game/AI/DesireUpdate.inl"

// Ensure DesireUpdate::operator=<int>(int) (_ZN12DesireUpdateaSIiEERS_T_) is
// always emitted inside the game module shared library so PGO/Clang builds do
// not leave it undefined and routed to libstubs.so's abort() stub.
template DesireUpdate& DesireUpdate::operator=<int>(int);
#endif
