#pragma once

#include <istream>
#include <map>
#include <sstream>
#include <stdexcept>
#include <string>
#include <vector>

struct Road {
    std::string destination;
    int metres;
};

using RoadNetwork = std::map<std::string, std::vector<Road>>;

inline RoadNetwork readRoads(std::istream& input) {
    RoadNetwork network;
    std::string line;
    int lineNumber = 0;
    while (std::getline(input, line)) {
        ++lineNumber;
        std::istringstream fields(line);
        std::string from, to, extra;
        int metres;
        if (!(fields >> from)) {
            continue;
        }
        if (!(fields >> to >> metres) || metres < 0 || (fields >> extra)) {
            std::ostringstream message;
            message << "Invalid road on line " << lineNumber;
            throw std::invalid_argument(message.str());
        }
        network[from].push_back({to, metres});
        network[to].push_back({from, metres});
    }
    if (input.bad() || network.empty()) {
        throw std::runtime_error("Cannot read road network");
    }
    return network;
}
