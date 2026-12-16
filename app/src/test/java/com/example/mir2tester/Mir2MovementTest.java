package com.example.mir2tester;

import org.junit.Test;
import static org.junit.Assert.*;

public class Mir2MovementTest {
    @Test public void mapsTouchVectorsToDelphiEightWayDirections() {
        Mir2Movement m=new Mir2Movement();
        m.setVector(0,-40,60); assertEquals(0,m.direction()); // up
        m.setVector(40,-40,60); assertEquals(1,m.direction()); // up-right
        m.setVector(40,0,60); assertEquals(2,m.direction()); // right
        m.setVector(40,40,60); assertEquals(3,m.direction()); // down-right
        m.setVector(0,40,60); assertEquals(4,m.direction()); // down
        m.setVector(-40,40,60); assertEquals(5,m.direction()); // down-left
        m.setVector(-40,0,60); assertEquals(6,m.direction()); // left
        m.setVector(-40,-40,60); assertEquals(7,m.direction()); // up-left
    }

    @Test public void tileDeltaAlwaysMatchesTheChosenDirectionOctant() {
        Mir2Movement m=new Mir2Movement();
        m.setVector(18,48,60);
        assertEquals(4,m.direction());
        assertEquals(0,m.tileDeltaX());
        assertEquals(1,m.tileDeltaY());
        m.setVector(45,18,60);
        assertEquals(2,m.direction());
        assertEquals(1,m.tileDeltaX());
        assertEquals(0,m.tileDeltaY());
        m.setVector(40,-40,60);
        assertEquals(1,m.direction());
        assertEquals(1,m.tileDeltaX());
        assertEquals(-1,m.tileDeltaY());
    }

    @Test public void movementSpeedIsMeasuredInMapCellsPerSecond() {
        Mir2Movement m=new Mir2Movement();
        m.setVector(0,-60,60);
        assertEquals(0f,m.getMapVelocityX(2.8f),0.0001f);
        assertEquals(-2.8f,m.getMapVelocityY(2.8f),0.0001f);
        m.setVector(60,0,60);
        assertEquals(4.4f,m.getMapVelocityX(4.4f),0.0001f);
        assertEquals(0f,m.getMapVelocityY(4.4f),0.0001f);
    }

    @Test public void releaseStopsMovement() {
        Mir2Movement m=new Mir2Movement();
        m.setVector(30,0,60);
        assertTrue(m.isActive());
        m.release();
        assertFalse(m.isActive());
        assertEquals(Mir2Movement.NONE,m.direction());
        assertEquals(0f,m.getMapVelocityX(4.4f),0.0001f);
    }
}
