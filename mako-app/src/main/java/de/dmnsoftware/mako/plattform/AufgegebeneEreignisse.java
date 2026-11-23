package de.dmnsoftware.mako.plattform;

import java.util.UUID;

interface AufgegebeneEreignisse {

  void sichern(UUID publikation, int versuche);
}
