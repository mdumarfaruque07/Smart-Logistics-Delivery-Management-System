#include "road_network.h"

#include <algorithm>
#include <fstream>
#include <functional>
#include <iostream>
#include <queue>
#include <utility>

struct Route {
    long long metres;
    std::vector<std::string> stops;
};

Route shortestRoute(const RoadNetwork& network, const std::string& start, const std::string& end) {
    if (!network.count(start) || !network.count(end)) {
        throw std::invalid_argument("Unknown location");
    }

    using Visit = std::pair<long long, std::string>;
    std::priority_queue<Visit, std::vector<Visit>, std::greater<Visit>> pending;
    std::map<std::string, long long> distance;
    std::map<std::string, std::string> previous;
    distance[start] = 0;
    pending.emplace(0, start);

    while (!pending.empty()) {
        const Visit visit = pending.top();
        pending.pop();
        const auto& current = visit.second;
        if (visit.first != distance.at(current)) {
            continue;
        }
        if (current == end) {
            std::vector<std::string> stops{end};
            while (stops.back() != start) {
                stops.push_back(previous.at(stops.back()));
            }
            std::reverse(stops.begin(), stops.end());
            return {visit.first, stops};
        }
        for (const Road& road : network.at(current)) {
            const long long candidate = visit.first + road.metres;
            const auto best = distance.find(road.destination);
            if (best == distance.end() || candidate < best->second) {
                distance[road.destination] = candidate;
                previous[road.destination] = current;
                pending.emplace(candidate, road.destination);
            }
        }
    }
    return {-1, {}};
}

int main(int argc, char* argv[]) {
    if (argc != 4) {
        std::cerr << "Usage: route <roads-file> <start> <end>\n";
        return 1;
    }
    try {
        std::ifstream file(argv[1]);
        const auto network = readRoads(file);
        const Route route = shortestRoute(network, argv[2], argv[3]);
        if (route.stops.empty()) {
            std::cerr << "No route available\n";
            return 2;
        }
        std::cout << route.metres;
        for (const auto& stop : route.stops) {
            std::cout << ' ' << stop;
        }
        std::cout << '\n';
    } catch (const std::exception& error) {
        std::cerr << error.what() << '\n';
        return 1;
    }
}
