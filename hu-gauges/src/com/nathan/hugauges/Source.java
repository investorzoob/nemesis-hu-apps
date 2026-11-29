package com.nathan.hugauges;

public interface Source {
    String name();
    String services();
    void poll(Sample s, Calib cal);
    void close();
}
