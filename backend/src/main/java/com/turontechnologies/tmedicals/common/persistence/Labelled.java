package com.turontechnologies.tmedicals.common.persistence;

/** An enum whose stored and JSON value is a label shared with the frontend, e.g. "Counter / Reception". */
public interface Labelled {

    String label();
}
