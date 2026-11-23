package de.dmnsoftware.edifact.syntax;

import java.io.IOException;

public final class EdifactLesefehler extends RuntimeException {

  private final long byteOffset;

  public EdifactLesefehler(String text, long byteOffset, IOException ursache) {
    super(text + " bei Byte " + byteOffset, ursache);
    this.byteOffset = byteOffset;
  }

  public long byteOffset() {
    return byteOffset;
  }
}
