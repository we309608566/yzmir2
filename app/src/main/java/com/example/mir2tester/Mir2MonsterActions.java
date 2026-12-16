package com.example.mir2tester;

import java.util.HashMap;
import java.util.Map;

/** Original ten-year Delphi monster/NPC action metadata, ported from GetRaceByPM and MA9..MA47. */
public final class Mir2MonsterActions {
    public static final class ActionInfo {
        public final int start, frame, skip, frameTime, useTick;
        ActionInfo(int start, int frame, int skip, int frameTime, int useTick) {
            this.start=start; this.frame=frame; this.skip=skip; this.frameTime=frameTime; this.useTick=useTick;
        }
    }
    public static final class MonsterAction {
        public final ActionInfo stand, walk, attack, critical, struck, die, death;
        MonsterAction(ActionInfo stand, ActionInfo walk, ActionInfo attack, ActionInfo critical,
                      ActionInfo struck, ActionInfo die, ActionInfo death) {
            this.stand=stand; this.walk=walk; this.attack=attack; this.critical=critical;
            this.struck=struck; this.die=die; this.death=death;
        }
    }
    private static ActionInfo a(int s,int f,int k,int t,int u){ return new ActionInfo(s,f,k,t,u); }
    private static final ActionInfo Z = a(0,0,0,0,0);
    private static final Map<Integer,MonsterAction> TABLES = new HashMap<>();
    static {

        TABLES.put(9, new MonsterAction(a(0,1,7,200,0), a(64,6,2,120,3), a(64,6,2,150,0), a(0,0,0,0,0), a(64,6,2,100,0), a(0,1,7,140,0), a(0,1,7,0,0)));
        TABLES.put(10, new MonsterAction(a(0,4,4,200,0), a(64,6,2,120,3), a(128,4,4,150,0), a(0,0,0,0,0), a(192,2,0,100,0), a(208,4,4,140,0), a(272,1,0,0,0)));
        TABLES.put(11, new MonsterAction(a(0,4,6,200,0), a(80,6,4,120,3), a(160,6,4,100,0), a(0,0,0,0,0), a(240,2,0,100,0), a(260,10,0,140,0), a(340,1,0,0,0)));
        TABLES.put(12, new MonsterAction(a(0,4,4,200,0), a(64,6,2,120,3), a(128,6,2,150,0), a(0,0,0,0,0), a(192,2,0,150,0), a(208,4,4,160,0), a(272,1,0,0,0)));
        TABLES.put(13, new MonsterAction(a(0,4,6,200,0), a(10,8,2,160,0), a(30,6,4,120,0), a(0,0,0,0,0), a(110,2,0,100,0), a(130,10,0,120,0), a(20,9,0,150,0)));
        TABLES.put(14, new MonsterAction(a(0,4,6,200,0), a(80,6,4,160,3), a(160,6,4,100,0), a(0,0,0,0,0), a(240,2,0,100,0), a(260,10,0,120,0), a(340,10,0,100,0)));
        TABLES.put(15, new MonsterAction(a(0,4,6,200,0), a(80,6,4,160,3), a(160,6,4,100,0), a(0,0,0,0,0), a(240,2,0,100,0), a(260,10,0,120,0), a(1,1,0,100,0)));
        TABLES.put(16, new MonsterAction(a(0,4,6,200,0), a(80,6,4,160,3), a(160,6,4,160,0), a(0,0,0,0,0), a(240,2,0,100,0), a(260,4,6,160,0), a(0,1,0,160,0)));
        TABLES.put(17, new MonsterAction(a(0,4,6,60,0), a(80,6,4,160,3), a(160,6,4,100,0), a(0,0,0,0,0), a(240,2,0,100,0), a(260,10,0,100,0), a(340,1,0,140,0)));
        TABLES.put(19, new MonsterAction(a(0,4,6,200,0), a(80,6,4,160,3), a(160,6,4,100,0), a(0,0,0,0,0), a(240,2,0,100,0), a(260,10,0,140,0), a(340,1,0,140,0)));
        TABLES.put(20, new MonsterAction(a(0,4,6,200,0), a(80,6,4,160,3), a(160,6,4,120,0), a(0,0,0,0,0), a(240,2,0,100,0), a(260,10,0,100,0), a(340,10,0,170,0)));
        TABLES.put(21, new MonsterAction(a(0,4,6,200,0), a(0,0,0,0,0), a(10,6,4,120,0), a(0,0,0,0,0), a(20,2,0,100,0), a(30,10,0,160,0), a(0,0,0,0,0)));
        TABLES.put(22, new MonsterAction(a(80,4,6,200,0), a(160,6,4,160,3), a(240,6,4,100,0), a(0,0,0,0,0), a(320,2,0,100,0), a(340,10,0,160,0), a(0,6,4,170,0)));
        TABLES.put(23, new MonsterAction(a(20,4,6,200,0), a(100,6,4,160,3), a(180,6,4,100,0), a(0,0,0,0,0), a(260,2,0,100,0), a(280,10,0,160,0), a(0,20,0,100,0)));
        TABLES.put(24, new MonsterAction(a(0,4,6,200,0), a(80,6,4,160,3), a(160,6,4,100,0), a(240,6,4,100,0), a(320,2,0,100,0), a(340,10,0,140,0), a(420,1,0,140,0)));
        TABLES.put(25, new MonsterAction(a(0,4,6,200,0), a(70,10,0,200,3), a(20,6,4,120,0), a(10,6,4,120,0), a(50,2,0,100,0), a(60,10,0,200,0), a(80,10,0,200,3)));
        TABLES.put(26, new MonsterAction(a(0,1,7,200,0), a(0,0,0,0,0), a(56,6,2,500,0), a(64,6,2,500,0), a(0,4,4,100,0), a(24,10,0,120,0), a(0,0,0,0,0)));
        TABLES.put(27, new MonsterAction(a(0,1,7,200,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,10,0,120,0), a(0,0,0,0,0)));
        TABLES.put(28, new MonsterAction(a(80,4,6,200,0), a(160,6,4,160,3), a(0,6,4,100,0), a(0,0,0,0,0), a(240,2,0,100,0), a(260,10,0,120,0), a(0,10,0,100,0)));
        TABLES.put(29, new MonsterAction(a(80,4,6,200,0), a(160,6,4,160,3), a(240,6,4,100,0), a(0,10,0,100,0), a(320,2,0,100,0), a(340,10,0,120,0), a(0,10,0,100,0)));
        TABLES.put(30, new MonsterAction(a(0,4,6,200,0), a(0,10,0,200,3), a(10,6,4,120,0), a(10,6,4,120,0), a(20,2,0,100,0), a(30,20,0,150,0), a(0,10,0,200,3)));
        TABLES.put(31, new MonsterAction(a(0,4,6,200,0), a(0,10,0,200,3), a(10,6,4,120,0), a(0,6,4,120,0), a(0,2,8,100,0), a(20,10,0,200,0), a(0,10,0,200,3)));
        TABLES.put(32, new MonsterAction(a(0,1,9,200,0), a(0,6,4,200,3), a(0,6,4,120,0), a(0,6,4,120,0), a(0,2,8,100,0), a(80,10,0,80,0), a(80,10,0,200,3)));
        TABLES.put(33, new MonsterAction(a(0,4,6,200,0), a(80,6,4,200,3), a(160,6,4,120,0), a(340,6,4,120,0), a(240,2,0,100,0), a(260,10,0,200,0), a(260,10,0,200,0)));
        TABLES.put(34, new MonsterAction(a(0,4,6,200,0), a(80,6,4,200,3), a(160,6,4,120,0), a(320,6,4,120,0), a(400,2,0,100,0), a(420,20,0,200,0), a(420,20,0,200,0)));
        TABLES.put(35, new MonsterAction(a(0,4,6,200,0), a(0,0,0,0,0), a(30,10,0,150,0), a(0,0,0,0,0), a(0,1,9,0,0), a(0,0,0,0,0), a(0,0,0,0,0)));
        TABLES.put(36, new MonsterAction(a(0,4,6,200,0), a(0,0,0,0,0), a(30,20,0,150,0), a(0,0,0,0,0), a(0,1,9,0,0), a(0,0,0,0,0), a(0,0,0,0,0)));
        TABLES.put(37, new MonsterAction(a(30,4,6,200,0), a(0,0,0,0,0), a(30,4,6,150,0), a(0,0,0,0,0), a(0,1,9,0,0), a(0,0,0,0,0), a(0,0,0,0,0)));
        TABLES.put(38, new MonsterAction(a(0,4,6,200,0), a(0,0,0,0,0), a(80,6,4,150,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0)));
        TABLES.put(39, new MonsterAction(a(0,4,6,300,0), a(0,0,0,0,0), a(10,6,4,150,0), a(0,0,0,0,0), a(20,2,0,150,0), a(30,10,0,80,0), a(0,0,0,0,0)));
        TABLES.put(40, new MonsterAction(a(0,4,6,250,0), a(80,6,4,210,3), a(160,6,4,110,0), a(580,20,0,135,0), a(240,2,0,120,0), a(260,20,0,130,0), a(260,20,0,130,0)));
        TABLES.put(41, new MonsterAction(a(0,4,6,200,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0)));
        TABLES.put(42, new MonsterAction(a(0,4,6,200,0), a(10,8,2,160,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0), a(30,10,0,120,0), a(30,10,0,150,0)));
        TABLES.put(43, new MonsterAction(a(0,4,6,200,0), a(80,6,4,160,0), a(160,6,4,160,0), a(160,6,4,160,0), a(240,2,0,150,0), a(260,10,0,120,0), a(340,10,0,100,0)));
        TABLES.put(44, new MonsterAction(a(0,10,0,300,0), a(10,6,4,150,0), a(20,6,4,150,0), a(40,10,0,150,0), a(40,2,8,150,0), a(30,6,4,150,0), a(0,0,0,0,0)));
        TABLES.put(45, new MonsterAction(a(0,10,0,300,0), a(0,10,0,300,0), a(10,10,0,300,0), a(10,10,0,100,0), a(0,1,9,300,0), a(0,1,9,300,0), a(0,1,9,300,0)));
        TABLES.put(46, new MonsterAction(a(0,20,0,100,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0), a(0,0,0,0,0)));
        TABLES.put(47, new MonsterAction(a(0,4,6,200,0), a(80,6,4,200,3), a(160,6,4,120,0), a(260,6,4,120,0), a(240,2,0,100,0), a(524,6,0,200,0), a(524,6,0,200,0)));
    }

    public static MonsterAction forRace(int race, int appearance) {
        if (race == 50) return forNpcAppearance(appearance);
        switch (race) {
            case 9: return TABLES.get(9);
            case 10: return TABLES.get(10);
            case 11: return TABLES.get(11);
            case 12: case 24: return TABLES.get(12);
            case 13: case 14: case 17: case 18: case 23: return TABLES.get(14);
            case 15: case 22: return TABLES.get(15);
            case 16: return TABLES.get(16);
            case 19: case 20: case 21: case 37: case 40: case 45: case 52: case 53:
            case 64: case 65: case 66: case 67: case 68: case 69: case 73: case 74: case 79:
                return TABLES.get(19);
            case 30: case 31: return TABLES.get(17);
            case 41: case 42: return TABLES.get(20);
            case 48: case 49: return TABLES.get(23);
            case 32: return TABLES.get(24);
            case 33: return TABLES.get(25);
            case 34: case 90: return TABLES.get(30);
            case 35: return TABLES.get(31);
            case 36: return TABLES.get(32);
            case 43: return TABLES.get(21);
            case 47: return TABLES.get(22);
            case 54: return TABLES.get(28);
            case 55: return TABLES.get(29);
            case 60: case 61: case 62: case 70: case 71: case 72: return TABLES.get(33);
            case 63: return TABLES.get(34);
            case 75: case 77: return TABLES.get(39);
            case 76: return TABLES.get(38);
            case 78: return TABLES.get(40);
            case 80: return TABLES.get(42);
            case 81: return TABLES.get(43);
            case 83: return TABLES.get(44);
            case 84: case 85: case 86: case 87: case 88: case 89: return TABLES.get(45);
            case 98: return TABLES.get(27);
            case 99: return TABLES.get(26);
            default: return TABLES.get(19);
        }
    }

    private static MonsterAction forNpcAppearance(int appearance) {
        if (appearance == 23) return TABLES.get(36);
        if (appearance == 24 || appearance == 25 || appearance == 27 || appearance == 32) return TABLES.get(37);
        if (appearance >= 35 && appearance <= 41) return TABLES.get(41);
        if (appearance >= 42 && appearance <= 47) return TABLES.get(46);
        if ((appearance >= 48 && appearance <= 50) || (appearance >= 52 && appearance <= 53)) return TABLES.get(41);
        return TABLES.get(35);
    }

    public static int frameIndex(ActionInfo info, int direction, long now, long startTime, boolean loop) {
        if (info == null || info.frame <= 0) return -1;
        long elapsed = Math.max(0L, now - startTime);
        int frame = (int)(elapsed / Math.max(1, info.frameTime));
        frame = loop ? frame % info.frame : Math.min(info.frame - 1, frame);
        return info.start + (direction & 7) * (info.frame + info.skip) + frame;
    }

    public static int getMonOffset(int appearance) {
        int race = appearance / 10, pos = appearance % 10;
        switch (race) {
            case 0: return pos * 280;
            case 1: return pos * 230;
            case 2: case 3: case 7: case 8: case 9: case 10: case 11: case 12:
            case 14: case 15: case 16: return pos * 360;
            case 4: return pos == 1 ? 600 : pos * 360;
            case 5: return pos * 430;
            case 6: return pos * 440;
            case 13:
                switch(pos){case 0:return 0;case 1:return 360;case 2:return 440;case 3:return 550;default:return pos*360;}
            case 17: return pos == 2 ? 920 : pos * 350;
            case 18: { int[] a={0,520,950}; return pos<a.length?a[pos]:0; }
            case 19: { int[] a={0,370,810,1250,1630,2010,2390}; return pos<a.length?a[pos]:0; }
            case 20: { int[] a={0,360,720,1080,1440,1800,2350,3060}; return pos<a.length?a[pos]:0; }
            case 21: { int[] a={0,460,820,1180,1540,1900,2440,2570,2700}; return pos<a.length?a[pos]:0; }
            case 22: { int[] a={0,430,1290,1810}; return pos<a.length?a[pos]:0; }
            case 23: { int[] a={0,440,820,1360,1420,1450,1560,1670,2270,2700}; return pos<a.length?a[pos]:0; }
            case 24: { int[] a={0,350,700,1050,1650,3100,3450,3880,4230,4580}; return pos<a.length?a[pos]:0; }
            case 25: { int[] a={0,350,700,1050,1400,1750,2180,2530,3000,3810}; return pos<a.length?a[pos]:0; }
            case 26: { int[] a={0,370,720,1080,1430,1780,2290,2720,3150,4000}; return pos<a.length?a[pos]:0; }
            case 27: { int[] a={0,350,700,1210,1720,2170,2250,2720}; return pos<a.length?a[pos]:0; }
            case 80: { int[] a={0,80,300,301,302,320,321,322,321}; return pos<a.length?a[pos]:0; }
            case 90: { int[] a={80,168,184,200}; return pos<a.length?a[pos]:0; }
            default: return pos * 280;
        }
    }

    public static int getNpcOffset(int appearance) {
        if (appearance <= 22) return appearance * 60;
        switch (appearance) {
            case 23: return 1380;
            case 24: case 25: return (appearance-24)*60+1470;
            case 26: case 28: case 29: case 30: case 31: case 33: case 34: case 35:
            case 36: case 37: case 38: case 39: case 40: case 41: return (appearance-26)*60+1620;
            case 27: case 32: return (appearance-26)*60+1590;
            case 42: case 43: return 2580;
            case 44: case 45: case 46: case 47: return 2640;
            case 48: case 49: case 50: return (appearance-48)*60+2700;
            case 51: return 2880;
            case 52: return 2960;
            case 53: return 3020;
            case 58: return 3270;
            case 59: return 3290;
            case 60: return 3330;
            case 61: case 62: case 63: case 64: return 3350;
            case 65: return 3430;
            case 66: return 3450;
            case 67: return 3500;
            case 68: return 3570;
            case 75: return 3730;
            case 76: return 3810;
            case 81: return 4070;
            case 82: return 4110;
            case 83: return 4150;
            default:
                if (appearance >= 54 && appearance <= 57) return (appearance-54)*60+3070;
                if (appearance >= 69 && appearance <= 74) return (appearance-69)*20+3610;
                if (appearance >= 77 && appearance <= 80) return (appearance-77)*20+3850;
                return 0;
        }
    }

    private Mir2MonsterActions() {}
}