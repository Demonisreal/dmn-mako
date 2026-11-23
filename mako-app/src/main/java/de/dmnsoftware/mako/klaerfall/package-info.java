@ApplicationModule(
    allowedDependencies = {
      "transport :: api",
      "edifact :: api",
      "pruefung :: api",
      "prozesse :: api",
      "messwerte :: api"
    })
package de.dmnsoftware.mako.klaerfall;

import org.springframework.modulith.ApplicationModule;
