#pragma once

#include <cstddef>

inline int uacRateWIndexPlain( int clockId )
{
    return( clockId );
}

inline int uacRateWIndexShifted( int clockId, int acIf )
{
    return((( clockId & 0xFF ) << 8 ) | ( acIf > 0 ? acIf : 0 ));
}

inline int uacSelectorWIndexShifted( int selectorId, int acIf )
{
    return((( selectorId & 0xFF ) << 8 ) | ( acIf > 0 ? acIf : 0 ));
}

inline int uacSelectorPin( int zeroBasedIndex )
{
    return( zeroBasedIndex + 1 );
}

inline int uacUrbCount( int mfps, int packetsPerUrb, int depthMs )
{
    const int packets = depthMs * mfps / 1000;
    const int per = packetsPerUrb > 0 ? packetsPerUrb : 1;
    const int urbs = packets / per;
    return( urbs < 2 ? 2 : urbs );
}

inline int uacFadePackets( int mfps, int fadeMs )
{
    const int n = fadeMs * mfps / 1000;
    return( n < 1 ? 1 : n );
}

inline bool uacPacketFits( int maxPacket, size_t frameBytes, int rate, int mfps )
{
    if( maxPacket <= 0 || frameBytes == 0 || rate <= 0 || mfps <= 0 )
    {
        return( true );
    }
    const size_t limit = static_cast< size_t >( maxPacket ) / frameBytes;
    const size_t need = static_cast< size_t >( rate ) / static_cast< size_t >( mfps );
    return( limit == 0 || need <= limit );
}

inline bool uacRateDeclared( const int* rates, int count, int minRate, int maxRate, int rate )
{
    for( int i = 0; i < count; i++ )
    {
        if( rates[ i ] == rate )
        {
            return( true );
        }
    }
    return( minRate > 0 && rate >= minRate && rate <= maxRate );
}
