#include "../app/src/main/cpp/uac-policy.h"

#include <cstdio>

static int failures = 0;

static void check( const char* name, long long got, long long want )
{
    if( got != want )
    {
        std::printf( "FAIL %s: got %lld want %lld\n", name, got, want );
        ++failures;
    }
    else
    {
        std::printf( "ok   %s = %lld\n", name, got );
    }
}

static void checkBool( const char* name, bool got, bool want )
{
    check( name, got ? 1 : 0, want ? 1 : 0 );
}

int main()
{
    check( "rate plain(30)", uacRateWIndexPlain( 30 ), 30 );
    check( "rate shifted(30,0)", uacRateWIndexShifted( 30, 0 ), 0x1E00 );
    check( "rate shifted(30,2)", uacRateWIndexShifted( 30, 2 ), 0x1E02 );
    check( "rate shifted(1,1)", uacRateWIndexShifted( 1, 1 ), 0x0101 );
    check( "selector shifted(27,0)", uacSelectorWIndexShifted( 27, 0 ), 0x1B00 );
    check( "selector pin(0)", uacSelectorPin( 0 ), 1 );
    check( "selector pin(1)", uacSelectorPin( 1 ), 2 );
    check( "urb hs 8000/24/60", uacUrbCount( 8000, 24, 60 ), 20 );
    check( "urb fs 1000/24/60", uacUrbCount( 1000, 24, 60 ), 2 );
    check( "fade hs", uacFadePackets( 8000, 2 ), 16 );
    check( "fade fs", uacFadePackets( 1000, 2 ), 2 );
    checkBool( "fits 192B 4B 48000@fs", uacPacketFits( 192, 4, 48000, 1000 ), true );
    checkBool( "fits 192B 4B 96000@fs", uacPacketFits( 192, 4, 96000, 1000 ), false );
    checkBool( "fits 400B 8B 384000@hs", uacPacketFits( 400, 8, 384000, 8000 ), true );
    const int rates[] = { 48000 };
    checkBool( "declared 48000", uacRateDeclared( rates, 1, 0, 0, 48000 ), true );
    checkBool( "declared 44100", uacRateDeclared( rates, 1, 0, 0, 44100 ), false );
    checkBool( "declared range", uacRateDeclared( nullptr, 0, 44100, 96000, 88200 ), true );
    std::printf( failures == 0 ? "ALL PASS\n" : "%d FAILURES\n", failures );
    return failures == 0 ? 0 : 1;
}
