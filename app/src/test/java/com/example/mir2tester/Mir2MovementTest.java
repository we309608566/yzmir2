package com.example.mir2tester;

import org.junit.Test;
import static org.junit.Assert.*;

public class Mir2MovementTest {
    @Test public void mapsScreenVectorsToIsometricEightWayDirections() {
        Mir2Movement m=new Mir2Movement();
        // Screen cardinals map to diagonal world directions in 48x32 projection.
        m.setVector(0,-40,60); assertEquals(7,m.direction()); // NW
        m.setVector(40,0,60); assertEquals(1,m.direction());  // NE
        m.setVector(0,40,60); assertEquals(3,m.direction());  // SE
        m.setVector(-40,0,60); assertEquals(5,m.direction()); // SW
        // Screen diagonals map to the four world-axis directions.
        m.setVector(40,-40,60); assertEquals(0,m.direction()); // N
        m.setVector(40,40,60); assertEquals(2,m.direction());  // E
        m.setVector(-40,40,60); assertEquals(4,m.direction()); // S
        m.setVector(-40,-40,60); assertEquals(6,m.direction()); // W
    }
    @Test public void releaseStopsMovement() {
        Mir2Movement m=new Mir2Movement();m.setVector(30,0,60);assertTrue(m.isActive());
        m.release();assertFalse(m.isActive());assertEquals(Mir2Movement.NONE,m.direction());
    }
}