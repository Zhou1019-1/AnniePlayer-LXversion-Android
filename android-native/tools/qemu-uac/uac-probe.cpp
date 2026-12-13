#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <linux/usbdevice_fs.h>
#include <stddef.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>

#include "../../app/src/main/cpp/uac-policy.h"

#define EP0_TIMEOUT 1000

static int ctrl( int fd, uint8_t reqType, uint8_t req, uint16_t value, uint16_t index, void* data, uint16_t len )
{
    struct usbdevfs_ctrltransfer t;
    memset( &t, 0, sizeof( t ) );
    t.bRequestType = reqType;
    t.bRequest = req;
    t.wValue = value;
    t.wIndex = index;
    t.wLength = len;
    t.timeout = EP0_TIMEOUT;
    t.data = data;
    const int rc = ioctl( fd, USBDEVFS_CONTROL, &t );
    if( rc < 0 )
    {
        return( -errno );
    }
    return( rc );
}

static const char* speedName( int code )
{
    switch( code )
    {
        case 1: return( "low" );
        case 2: return( "full" );
        case 3: return( "high" );
        case 4: return( "wireless" );
        case 5: return( "super" );
        case 6: return( "super+" );
        default: return( "unknown" );
    }
}

static int mfpsOf( int code )
{
    return( code >= 3 ? 8000 : 1000 );
}

static void hexdump( const char* tag, const uint8_t* b, int n )
{
    printf( "%s", tag );
    for( int i = 0; i < n; i++ )
    {
        printf( " %02X", b[ i ] );
    }
    printf( "\n" );
}

static int gAckIf = -1;
static int gPlaybackIf = -1;
static int gPlaybackAlt = -1;
static int gPlaybackStreamAlt = -1;
static int gPlaybackEp = -1;
static int gPlaybackEpAttr = -1;
static int gPlaybackMaxPkt = 0;
static int gSpeedMfps = 1000;
static int gPlaybackAltCount = 0;
static int gChannels = 0;
static int gSubframe = 0;
static int gBitRes = 0;
static int gFormatTag = -1;
static int gNRates = 0;
static int gRates[ 8 ];
static int gMinRate = 0;
static int gMaxRate = 0;
static int gAltIf[ 16 ];
static int gAltValue[ 16 ];

static void parseConfig( const uint8_t* p, int total )
{
    int off = 0;
    int iface = -1;
    int alt = -1;
    int epAddr = -1;
    int ifSub = -1;
    while( off + 2 <= total )
    {
        const int len = p[ off ];
        if( len < 2 || off + len > total )
        {
            break;
        }
        const int type = p[ off + 1 ];
        if( type == 0x04 && len >= 9 )
        {
            iface = p[ off + 2 ];
            alt = p[ off + 3 ];
            epAddr = -1;
            ifSub = p[ off + 6 ];
            printf( "[DESC] if=%d alt=%d eps=%d class=%02X sub=%02X proto=%02X\n",
                    iface, alt, p[ off + 4 ], p[ off + 5 ], p[ off + 6 ], p[ off + 7 ] );
            if( p[ off + 5 ] == 0x01 && p[ off + 6 ] == 0x01 && gAckIf < 0 )
            {
                gAckIf = iface;
            }
            if( p[ off + 5 ] == 0x01 && p[ off + 6 ] == 0x02 )
            {
                if( gPlaybackIf < 0 )
                {
                    gPlaybackIf = iface;
                }
                if( gPlaybackIf == iface )
                {
                    if( gPlaybackAlt < 0 )
                    {
                        gPlaybackAlt = alt;
                    }
                    if( gPlaybackAltCount < 16 )
                    {
                        gAltIf[ gPlaybackAltCount ] = iface;
                        gAltValue[ gPlaybackAltCount ] = alt;
                        gPlaybackAltCount++;
                    }
                }
            }
        }
        else if( type == 0x05 && len >= 7 )
        {
            epAddr = p[ off + 2 ];
            printf( "[DESC] endpoint if=%d alt=%d ep=0x%02X attr=0x%02X maxpkt=%d interval=%d\n",
                    iface, alt, epAddr, p[ off + 3 ], p[ off + 4 ] | ( p[ off + 5 ] << 8 ), p[ off + 6 ] );
            if( iface == gPlaybackIf && ( p[ off + 3 ] & 0x03 ) == 0x01 && gPlaybackEp < 0 )
            {
                gPlaybackEp = epAddr;
                gPlaybackEpAttr = p[ off + 3 ];
                gPlaybackMaxPkt = p[ off + 4 ] | ( p[ off + 5 ] << 8 );
                gPlaybackStreamAlt = alt;
            }
        }
        else if( type == 0x24 )
        {
            printf( "[DESC] cs_iface len=%d if=%d alt=%d subtype=0x%02X", len, iface, alt, len > 2 ? p[ off + 2 ] : 0 );
            for( int i = 3; i < len; i++ )
            {
                printf( " %02X", p[ off + i ] );
            }
            printf( "\n" );
            const int sub = len > 2 ? p[ off + 2 ] : -1;
            if( ifSub == 0x02 && sub == 0x01 && len >= 7 )
            {
                gFormatTag = p[ off + 5 ] | ( p[ off + 6 ] << 8 );
                printf( "[FORMAT] as_general if=%d alt=%d terminalLink=%d delay=%d tag=0x%04X\n",
                        iface, alt, p[ off + 3 ], p[ off + 4 ], gFormatTag );
            }
            if( ifSub == 0x02 && sub == 0x02 && len >= 8 )
            {
                gChannels = p[ off + 4 ];
                gSubframe = p[ off + 5 ];
                gBitRes = p[ off + 6 ];
                const int nfreq = p[ off + 7 ];
                gNRates = 0;
                if( nfreq == 0 )
                {
                    int base = off + 8;
                    int lo = p[ base ] | ( p[ base + 1 ] << 8 ) | ( p[ base + 2 ] << 16 );
                    int hi = p[ base + 3 ] | ( p[ base + 4 ] << 8 ) | ( p[ base + 5 ] << 16 );
                    gMinRate = lo;
                    gMaxRate = hi;
                    printf( "[FORMAT] type1 if=%d alt=%d formatType=%d ch=%d subframe=%d bitres=%d continuous=%d..%d\n",
                            iface, alt, p[ off + 3 ], gChannels, gSubframe, gBitRes, lo, hi );
                }
                else
                {
                    for( int r = 0; r < nfreq && r < 8 && off + 8 + r * 3 + 2 < total; r++ )
                    {
                        const int base = off + 8 + r * 3;
                        gRates[ gNRates++ ] = p[ base ] | ( p[ base + 1 ] << 8 ) | ( p[ base + 2 ] << 16 );
                    }
                    printf( "[FORMAT] type1 if=%d alt=%d formatType=%d ch=%d subframe=%d bitres=%d count=%d",
                            iface, alt, p[ off + 3 ], gChannels, gSubframe, gBitRes, nfreq );
                    for( int r = 0; r < gNRates; r++ )
                    {
                        printf( " %d", gRates[ r ] );
                    }
                    printf( "\n" );
                }
            }
        }
        else if( type == 0x25 )
        {
            printf( "[DESC] cs_endpoint len=%d ep=0x%02X subtype=0x%02X", len, epAddr, len > 2 ? p[ off + 2 ] : 0 );
            for( int i = 3; i < len; i++ )
            {
                printf( " %02X", p[ off + i ] );
            }
            printf( "\n" );
        }
        off += len;
    }
}

static int classGet( int fd, const char* tag, int wIndex, int wValue, int bytes )
{
    uint8_t buf[ 32 ];
    memset( buf, 0, sizeof( buf ) );
    const int rc = ctrl( fd, 0xA1, 0x81, ( uint16_t )wValue, ( uint16_t )wIndex, buf, ( uint16_t )bytes );
    printf( "[%s] wIndex=0x%04X wValue=0x%04X -> rc=%d", tag, wIndex, wValue, rc );
    if( rc > 0 )
    {
        printf( " data=" );
        for( int i = 0; i < rc; i++ )
        {
            printf( "%02X", buf[ i ] );
        }
    }
    printf( "\n" );
    return( rc );
}

static int epGet( int fd, const char* tag, int epAddr, int wValue, int bytes )
{
    uint8_t buf[ 32 ];
    memset( buf, 0, sizeof( buf ) );
    const int rc = ctrl( fd, 0xA2, 0x81, ( uint16_t )wValue, ( uint16_t )epAddr, buf, ( uint16_t )bytes );
    printf( "[%s] wIndex=0x%04X wValue=0x%04X -> rc=%d", tag, epAddr, wValue, rc );
    if( rc > 0 )
    {
        printf( " data=" );
        for( int i = 0; i < rc; i++ )
        {
            printf( "%02X", buf[ i ] );
        }
    }
    printf( "\n" );
    return( rc );
}

static int epSet( int fd, const char* tag, int epAddr, int wValue, const uint8_t* data, int bytes )
{
    const int rc = ctrl( fd, 0x22, 0x01, ( uint16_t )wValue, ( uint16_t )epAddr, ( void* )data, ( uint16_t )bytes );
    printf( "[%s] wIndex=0x%04X wValue=0x%04X len=%d -> rc=%d\n", tag, epAddr, wValue, bytes, rc );
    return( rc );
}

#define PPU 24
#define MAX_ISO_URB 32

struct IsoSlot
{
    struct usbdevfs_urb urb;
    struct usbdevfs_iso_packet_desc desc[ PPU ];
    uint8_t buf[ PPU * 1152 ];
};

static int isoTest( int fd, int epAddr, int maxpkt, int urbCount, int completionsTarget, int altIf, int streamAlt )
{
    if( maxpkt <= 0 || maxpkt > 1152 )
    {
        printf( "[ISO] skip: maxpkt=%d\n", maxpkt );
        return( 0 );
    }
    if( urbCount < 1 || urbCount > MAX_ISO_URB )
    {
        printf( "[ISO] skip: urbCount=%d\n", urbCount );
        return( 0 );
    }
    struct usbdevfs_setinterface si;
    si.interface = altIf;
    si.altsetting = streamAlt;
    printf( "[ISO] set alt=%d rc=%d\n", streamAlt, ioctl( fd, USBDEVFS_SETINTERFACE, &si ) );

    static IsoSlot slots[ MAX_ISO_URB ];
    const int stride = maxpkt;
    for( int u = 0; u < urbCount; u++ )
    {
        memset( &slots[ u ], 0, offsetof( IsoSlot, buf ));
        for( int p = 0; p < PPU; p++ )
        {
            slots[ u ].desc[ p ].length = ( uint32_t )stride;
            slots[ u ].buf[ p * stride ] = ( uint8_t )( 0x40 + u );
        }
        slots[ u ].urb.type = USBDEVFS_URB_TYPE_ISO;
        slots[ u ].urb.endpoint = ( unsigned char )epAddr;
        slots[ u ].urb.flags = USBDEVFS_URB_ISO_ASAP;
        slots[ u ].urb.buffer = slots[ u ].buf;
        slots[ u ].urb.buffer_length = ( unsigned int )( PPU * stride );
        slots[ u ].urb.number_of_packets = PPU;
        slots[ u ].urb.usercontext = slots[ u ].buf;
        const int src = ioctl( fd, USBDEVFS_SUBMITURB, &slots[ u ].urb );
        printf( "[ISO] submit urb#%d len=%u packets=%d rc=%d errno=%d\n",
                u, slots[ u ].urb.buffer_length, PPU, src, src < 0 ? errno : 0 );
        if( src < 0 )
        {
            return( -errno );
        }
    }

    int done = 0;
    int badStatus = 0;
    int shortPackets = 0;
    long bytes = 0;
    while( done < completionsTarget )
    {
        struct usbdevfs_urb* reaped = NULL;
        const int rc = ioctl( fd, USBDEVFS_REAPURB, &reaped );
        if( rc < 0 )
        {
            printf( "[ISO] reap rc=%d errno=%d\n", rc, errno );
            break;
        }
        ++done;
        if( reaped->status != 0 || reaped->error_count != 0 )
        {
            ++badStatus;
            if( badStatus <= 4 )
            {
                printf( "[ISO] urb#%d status=%d errcount=%d\n", done, reaped->status, reaped->error_count );
            }
        }
        for( int p = 0; p < ( int )reaped->number_of_packets; p++ )
        {
            const int st = reaped->iso_frame_desc[ p ].status;
            const int al = ( int )reaped->iso_frame_desc[ p ].actual_length;
            bytes += al;
            if( st != 0 || al != stride )
            {
                ++shortPackets;
                if( shortPackets <= 4 )
                {
                    printf( "[ISO] packet status=%d actual=%d want=%d\n", st, al, stride );
                }
            }
        }
        const int src = ioctl( fd, USBDEVFS_SUBMITURB, reaped );
        if( src < 0 )
        {
            printf( "[ISO] resubmit rc=%d errno=%d at completion %d\n", src, errno, done );
            break;
        }
    }
    printf( "[ISO] completions=%d badUrb=%d badPackets=%d bytes=%ld\n", done, badStatus, shortPackets, bytes );

    struct usbdevfs_urb* pending = NULL;
    int killed = 0;
    while( ioctl( fd, USBDEVFS_REAPURBNDELAY, &pending ) == 0 )
    {
        ++killed;
        if( killed > MAX_ISO_URB )
        {
            break;
        }
    }
    printf( "[ISO] drained-after-stream=%d\n", killed );

    struct usbdevfs_urb* live[ 2 ] = { NULL, NULL };
    for( int u = 0; u < 2; u++ )
    {
        const int src = ioctl( fd, USBDEVFS_SUBMITURB, &slots[ u ].urb );
        if( src == 0 )
        {
            live[ u ] = &slots[ u ].urb;
        }
        printf( "[ISO] resubmit for teardown urb#%d rc=%d errno=%d\n", u, src, src < 0 ? errno : 0 );
    }
    si.interface = altIf;
    si.altsetting = 0;
    const int altWhilePending = ioctl( fd, USBDEVFS_SETINTERFACE, &si );
    printf( "[ISO] set alt=0 while URBs pending -> rc=%d errno=%d\n", altWhilePending, errno );
    for( int u = 0; u < 2; u++ )
    {
        if( live[ u ] != NULL )
        {
            const int drc = ioctl( fd, USBDEVFS_DISCARDURB, live[ u ] );
            printf( "[ISO] discard urb#%d rc=%d errno=%d\n", u, drc, drc < 0 ? errno : 0 );
        }
    }
    killed = 0;
    while( ioctl( fd, USBDEVFS_REAPURBNDELAY, &pending ) == 0 )
    {
        ++killed;
        if( killed > MAX_ISO_URB )
        {
            break;
        }
    }
    printf( "[ISO] drained-after-discard=%d\n", killed );
    printf( "[ISO] retry set alt=0 rc=%d errno=%d\n", ioctl( fd, USBDEVFS_SETINTERFACE, &si ), errno );
    return( 0 );
}

int main( int argc, char** argv )
{
    int skipRate = 0;
    for( int i = 1; i < argc; i++ )
    {
        if( strcmp( argv[ i ], "--no-rate" ) == 0 )
        {
            skipRate = 1;
        }
    }
    for( int i = 0; i < 16; i++ )
    {
        gAltIf[ i ] = -1;
        gAltValue[ i ] = -1;
    }

    char path[ 64 ];
    int fd = -1;
    for( int bus = 1; bus <= 8 && fd < 0; bus++ )
    {
        for( int dev = 1; dev <= 32 && fd < 0; dev++ )
        {
            snprintf( path, sizeof( path ), "/dev/bus/usb/%03d/%03d", bus, dev );
            const int t = open( path, O_RDWR );
            if( t < 0 )
            {
                continue;
            }
            uint8_t dd[ 18 ];
            memset( dd, 0, sizeof( dd ) );
            const int rc = ctrl( t, 0x80, 0x06, 0x0100, 0, dd, 18 );
            if( rc != 18 )
            {
                close( t );
                continue;
            }
            const int vid = dd[ 8 ] | ( dd[ 9 ] << 8 );
            const int pid = dd[ 10 ] | ( dd[ 11 ] << 8 );
            const int speedCode = ioctl( t, USBDEVFS_GET_SPEED, 0 );
            printf( "[ENUM] %s vid:pid=%04x:%04x bcdUSB=%02X%02X class=%02X sub=%02X speed=%s mfps=%d\n",
                    path, vid, pid, dd[ 3 ], dd[ 2 ], dd[ 4 ], dd[ 5 ], speedName( speedCode ), mfpsOf( speedCode ) );
            if( vid == 0x1d6b )
            {
                close( t );
                continue;
            }
            gSpeedMfps = mfpsOf( speedCode );
            fd = t;
        }
    }

    if( fd < 0 )
    {
        printf( "[FATAL] no non-hub usb device found under /dev/bus/usb\n" );
        return( 3 );
    }

    printf( "[OPEN] %s fd=%d\n", path, fd );

    uint8_t cfgHead[ 9 ];
    memset( cfgHead, 0, sizeof( cfgHead ) );
    int rc = ctrl( fd, 0x80, 0x06, 0x0200, 0, cfgHead, 9 );
    printf( "[CFG] head rc=%d bNumInterfaces=%d bmAttributes=0x%02X bMaxPower=%d\n",
            rc, cfgHead[ 4 ], cfgHead[ 7 ], cfgHead[ 8 ] );

    const int total = cfgHead[ 2 ] | ( cfgHead[ 3 ] << 8 );
    static uint8_t cfg[ 4096 ];
    memset( cfg, 0, sizeof( cfg ) );
    rc = ctrl( fd, 0x80, 0x06, 0x0200, 0, cfg, ( uint16_t )( total > 4096 ? 4096 : total ) );
    printf( "[CFG] full rc=%d\n", rc );
    if( rc > 0 )
    {
        hexdump( "[RAW]", cfg, rc < 96 ? rc : 96 );
        parseConfig( cfg, rc );
    }

    printf( "[CFG] acIf=%d playbackIf=%d firstAlt=%d alts=%d\n", gAckIf, gPlaybackIf, gPlaybackAlt, gPlaybackAltCount );

    if( gAckIf >= 0 )
    {
        printf( "[CLAIM] if=%d rc=%d\n", gAckIf, ioctl( fd, USBDEVFS_CLAIMINTERFACE, &gAckIf ) );
    }
    if( gPlaybackIf >= 0 )
    {
        printf( "[CLAIM] if=%d rc=%d\n", gPlaybackIf, ioctl( fd, USBDEVFS_CLAIMINTERFACE, &gPlaybackIf ) );
    }

    printf( "=== GATE: low byte of wIndex decides the kernel check_ctrlrecip verdict ===\n" );
    classGet( fd, "GATE-raw30", 30, 0x0100, 1 );
    classGet( fd, "GATE-shifted30", ( 30 << 8 ) | ( gAckIf > 0 ? gAckIf : 0 ), 0x0100, 1 );
    classGet( fd, "GATE-raw0", 0x0000, 0x0100, 1 );
    classGet( fd, "GATE-raw1", 0x0001, 0x0100, 1 );
    classGet( fd, "GATE-shifted1", ( 1 << 8 ) | ( gAckIf > 0 ? gAckIf : 0 ), 0x0100, 1 );
    classGet( fd, "GATE-clock30-if1", ( 30 << 8 ) | 1, 0x0100, 1 );
    classGet( fd, "GATE-clock30-if7", ( 30 << 8 ) | 7, 0x0100, 1 );
    classGet( fd, "GATE-clock30-if0", ( 30 << 8 ) | 0, 0x0100, 1 );

    printf( "=== POLICY: pure decisions from uac-policy.h ===\n" );
    printf( "[POLICY] ratePlain(30)=0x%04X rateShifted(30,acIf=%d)=0x%04X\n",
            0xFFFF & uacRateWIndexPlain( 30 ), gAckIf, 0xFFFF & uacRateWIndexShifted( 30, gAckIf ) );
    printf( "[POLICY] ratePlain(1)=0x%04X rateShifted(1,acIf=1)=0x%04X\n",
            0xFFFF & uacRateWIndexPlain( 1 ), 0xFFFF & uacRateWIndexShifted( 1, 1 ) );
    printf( "[POLICY] selector(30,%d)=0x%04X pin0=%d pin1=%d\n",
            gAckIf, 0xFFFF & uacSelectorWIndexShifted( 30, gAckIf ), uacSelectorPin( 0 ), uacSelectorPin( 1 ) );
    printf( "[POLICY] urb(mfps=8000,ppu=24,60ms)=%d urb(mfps=1000,ppu=24,60ms)=%d fade(8000,2)=%d fade(1000,2)=%d\n",
            uacUrbCount( 8000, 24, 60 ), uacUrbCount( 1000, 24, 60 ), uacFadePackets( 8000, 2 ), uacFadePackets( 1000, 2 ) );

    printf( "=== ALT: SET_INTERFACE walk with readback ===\n" );
    for( int i = 0; i < gPlaybackAltCount; i++ )
    {
        struct usbdevfs_setinterface si;
        si.interface = gAltIf[ i ];
        si.altsetting = gAltValue[ i ];
        const int src = ioctl( fd, USBDEVFS_SETINTERFACE, &si );
        unsigned char got = 0xEE;
        const int grc = ctrl( fd, 0x81, 0x0A, 0, ( uint16_t )gAltIf[ i ], &got, 1 );
        printf( "[ALT] if=%d alt=%d set_rc=%d get_rc=%d readback=%d\n", gAltIf[ i ], gAltValue[ i ], src, grc, got );
    }

    if( !skipRate && gPlaybackEp >= 0 )
    {
        printf( "=== RATE: endpoint-recipient control (0x22/0xA2), gated by bmAttributes bit0 ===\n" );
        const int writable = ( gPlaybackEpAttr & 0x01 ) != 0;
        printf( "[RATE] ep=0x%02X attr=0x%02X writable=%d\n", gPlaybackEp, gPlaybackEpAttr, writable );
        const int rates[ 3 ] = { 44100, 48000, 96000 };
        for( int r = 0; r < 3; r++ )
        {
            uint8_t val[ 3 ] = { ( uint8_t )( rates[ r ] & 0xFF ), ( uint8_t )( ( rates[ r ] >> 8 ) & 0xFF ),
                                 ( uint8_t )( ( rates[ r ] >> 16 ) & 0xFF ) };
            epSet( fd, "RATESET", gPlaybackEp, 0x0100, val, 3 );
            epGet( fd, "RATEGET", gPlaybackEp, 0x0100, 3 );
        }

        printf( "=== RATEMATRIX: which (recipient,index,wValue) the device actually accepts ===\n" );
        const int idxs[ 3 ] = { gAckIf, gPlaybackIf, gPlaybackEp };
        const int rtypes[ 2 ] = { 0x21, 0x22 };
        const int values[ 3 ] = { 0x0100, 0x0200, 0x0001 };
        uint8_t v48[ 3 ] = { 0x80, 0xBB, 0x00 };
        for( int t = 0; t < 2; t++ )
        {
            for( int i = 0; i < 3; i++ )
            {
                for( int v = 0; v < 3; v++ )
                {
                    uint8_t back[ 8 ];
                    memset( back, 0, sizeof( back ) );
                    const int src = ctrl( fd, ( uint8_t )rtypes[ t ], 0x01, ( uint16_t )values[ v ],
                                          ( uint16_t )idxs[ i ], v48, 3 );
                    const int grc = ctrl( fd, ( uint8_t )( rtypes[ t ] | 0x80 ), 0x81, ( uint16_t )values[ v ],
                                          ( uint16_t )idxs[ i ], back, 3 );
                    printf( "[RATEMATRIX] reqType=0x%02X index=0x%04X wValue=0x%04X set=%d get=%d data=%02X%02X%02X\n",
                            rtypes[ t ], idxs[ i ], values[ v ], src, grc, back[ 0 ], back[ 1 ], back[ 2 ] );
                }
            }
        }
    }

    if( !skipRate && gPlaybackEp >= 0 && gPlaybackMaxPkt > 0 )
    {
        const int frameBytes = gChannels * gSubframe;
        printf( "=== DECISION: what native-uac.cpp derives for this device ===\n" );
        printf( "[DECISION] ch=%d subframe=%d bitres=%d tag=0x%04X frameBytes=%d maxpkt=%d mfps=%d\n",
                gChannels, gSubframe, gBitRes, gFormatTag, frameBytes, gPlaybackMaxPkt, gSpeedMfps );
        const int probes[ 4 ] = { 44100, 48000, 96000, 384000 };
        for( int i = 0; i < 4; i++ )
        {
            const int declared = uacRateDeclared( gRates, gNRates, gMinRate, gMaxRate, probes[ i ] );
            const int fits = uacPacketFits( gPlaybackMaxPkt, ( size_t )frameBytes, probes[ i ], gSpeedMfps );
            printf( "[DECISION] rate=%d declared=%d packetFits=%d packetsPerSec=%d neededBytesPerPacket=%d\n",
                    probes[ i ], declared, fits, gSpeedMfps,
                    frameBytes * probes[ i ] / gSpeedMfps + ( ( frameBytes * probes[ i ] ) % gSpeedMfps != 0 ? 1 : 0 ) );
        }

        printf( "=== ISO: in-flight geometry from uac-policy.h ===\n" );
        const int urbs = uacUrbCount( gSpeedMfps, 24, 60 );
        printf( "[ISO] mfps=%d maxpkt=%d packetsPerUrb=24 urbCount=%d inFlight=%d packets (%d ms)\n",
                gSpeedMfps, gPlaybackMaxPkt, urbs, urbs * 24, urbs * 24 * 1000 / gSpeedMfps );
        printf( "[ISO] 48k stereo s16 fits: need=%d limit=%d ok=%d\n",
                48000 / gSpeedMfps, gPlaybackMaxPkt / frameBytes,
                uacPacketFits( gPlaybackMaxPkt, 4, 48000, gSpeedMfps ) );
        isoTest( fd, gPlaybackEp, gPlaybackMaxPkt, urbs, 40, gPlaybackIf, gPlaybackStreamAlt );

        printf( "=== ISO-WRONGRATE: 44100 packet size into a 48000-declared device ===\n" );
        isoTest( fd, gPlaybackEp, frameBytes * 44100 / gSpeedMfps, urbs, 20, gPlaybackIf, gPlaybackStreamAlt );
    }

    close( fd );
    printf( "[DONE]\n" );
    return( 0 );
}
