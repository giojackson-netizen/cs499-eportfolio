// Giovanni Jackson
// CS 300 Project Two - ABCU Advising Assistance Program
// CS 499 enhancement: indexed lookup and prerequisite graph traversal.
// Input format: course number, course title, optional prerequisite numbers.
// Blank prerequisite columns in the supplied CSV mean no prerequisite.

#include <algorithm>
#include <unordered_map>
#include <utility>
#include <cctype>
#include <fstream>
#include <iostream>
#include <string>
#include <vector>

using namespace std;

struct Course {
    string courseNumber;
    string courseTitle;
    vector<string> prerequisites;
};

// Remove surrounding whitespace, including Windows carriage returns.
string Trim(const string& text) {
    const size_t first = text.find_first_not_of(" \t\r\n");
    if (first == string::npos) {
        return "";
    }
    const size_t last = text.find_last_not_of(" \t\r\n");
    return text.substr(first, last - first + 1);
}

string Uppercase(string text) {
    for (char& character : text) {
        character = static_cast<char>(toupper(
            static_cast<unsigned char>(character)));
    }
    return text;
}

// The supplied file uses unquoted comma-separated fields.
// Keep empty columns so required fields can be checked separately.
vector<string> SplitFields(const string& line) {
    vector<string> fields;
    size_t start = 0;
    size_t comma = line.find(',');
    while (comma != string::npos) {
        fields.push_back(Trim(line.substr(start, comma - start)));
        start = comma + 1;
        comma = line.find(',', start);
    }
    fields.push_back(Trim(line.substr(start)));
    return fields;
}

struct Catalog {
    unordered_map<string, Course> byNumber;
    vector<string> sortedNumbers;
};

const Course* FindCourse(const Catalog& catalog, const string& number) {
    auto found = catalog.byNumber.find(number);
    return found == catalog.byNumber.end() ? nullptr : &found->second;
}

enum class Visit { Unvisited, Active, Done };

struct Frame {
    string number;
    size_t nextEdge;
};

// Explicit stack keeps long prerequisite chains off the process call stack.
// Append on exit so every prerequisite appears before the course needing it.
bool Traverse(const Catalog& catalog, const string& start,
              unordered_map<string, Visit>& state, vector<string>& order) {
    if (state[start] == Visit::Done) return true;
    vector<Frame> path{{start, 0}};
    state[start] = Visit::Active;
    while (!path.empty()) {
        Frame& frame = path.back();
        const auto& edges = catalog.byNumber.at(frame.number).prerequisites;
        if (frame.nextEdge == edges.size()) {
            state[frame.number] = Visit::Done;
            order.push_back(frame.number);
            path.pop_back();
            continue;
        }
        const string& next = edges[frame.nextEdge++];
        if (state[next] == Visit::Active) {
            auto first = find_if(path.begin(), path.end(), [&](const Frame& f) {
                return f.number == next;
            });
            cout << "Error: Prerequisite cycle: ";
            for (auto it = first; it != path.end(); ++it) cout << it->number << " -> ";
            cout << next << '\n';
            return false;
        }
        if (state[next] == Visit::Unvisited) {
            state[next] = Visit::Active;
            path.push_back({next, 0});
        }
    }
    return true;
}

// Validate a temporary catalog before replacing any previously loaded data.
bool LoadCourses(const string& filename, Catalog& courses) {
    ifstream input(filename);
    if (!input.is_open()) {
        cout << "Error: Could not open file: " << filename << '\n';
        return false;
    }

    Catalog pending;
    string line;
    size_t lineNumber = 0;
    while (getline(input, line)) {
        ++lineNumber;
        // Accept an optional UTF-8 byte-order mark on the first line.
        if (lineNumber == 1 && line.compare(0, 3, "\xEF\xBB\xBF") == 0) {
            line.erase(0, 3);
        }
        if (Trim(line).empty()) {
            continue;
        }
        const vector<string> fields = SplitFields(line);
        if (fields.size() < 2 || fields[0].empty() || fields[1].empty()) {
            cout << "Error: Missing course number or title on line "
                 << lineNumber << ".\n";
            return false;
        }

        Course course;
        course.courseNumber = Uppercase(fields[0]);
        course.courseTitle = fields[1];
        if (FindCourse(pending, course.courseNumber) != nullptr) {
            cout << "Error: Duplicate course " << course.courseNumber
                 << " on line " << lineNumber << ".\n";
            return false;
        }
        for (size_t index = 2; index < fields.size(); ++index) {
            // Supplied CSV pads unused prerequisite columns with blanks.
            if (!fields[index].empty()) {
                course.prerequisites.push_back(Uppercase(fields[index]));
            }
        }
        pending.sortedNumbers.push_back(course.courseNumber);
        pending.byNumber.emplace(course.courseNumber, course);
    }
    if (input.bad()) {
        cout << "Error: Could not finish reading the course file.\n";
        return false;
    }
    if (pending.sortedNumbers.empty()) {
        cout << "Error: The file contains no courses.\n";
        return false;
    }

    // Validate after reading all rows so prerequisites may appear later.
    for (const string& id : pending.sortedNumbers) {
        const Course& course = pending.byNumber.at(id);
        for (const string& prerequisite : course.prerequisites) {
            if (FindCourse(pending, prerequisite) == nullptr) {
                cout << "Error: Invalid prerequisite " << prerequisite
                     << " for " << course.courseNumber << ".\n";
                return false;
            }
        }
    }
    unordered_map<string, Visit> state;
    vector<string> completed;
    for (const string& id : pending.sortedNumbers) {
        if (!Traverse(pending, id, state, completed)) return false;
    }
    sort(pending.sortedNumbers.begin(), pending.sortedNumbers.end());
    courses = std::move(pending);
    cout << "Courses loaded successfully: " << courses.byNumber.size() << ".\n";
    return true;
}

void PrintCourseList(const Catalog& courses) {
    cout << "Course catalog in alphanumeric order:\n";
    for (const string& id : courses.sortedNumbers) {
        cout << id << ", " << courses.byNumber.at(id).courseTitle << '\n';
    }
}

void PrintCourse(const Catalog& courses, const string& number) {
    const Course* course = FindCourse(courses, Uppercase(Trim(number)));
    if (course == nullptr) {
        cout << "Course not found.\n";
        return;
    }
    cout << course->courseNumber << ", " << course->courseTitle << '\n';
    if (course->prerequisites.empty()) {
        cout << "Prerequisites: None\n";
        return;
    }
    // Include prerequisite titles as required by the project directions.
    cout << "Prerequisites:\n";
    for (const string& numberRequired : course->prerequisites) {
        const Course* required = FindCourse(courses, numberRequired);
        if (required != nullptr) {
            cout << required->courseNumber << ", "
                 << required->courseTitle << '\n';
        } else {
            cout << "Error: Prerequisite course not found: "
                 << numberRequired << '\n';
        }
    }
    unordered_map<string, Visit> state;
    vector<string> order;
    Traverse(courses, course->courseNumber, state, order);
    order.pop_back(); // Exclude the requested course itself.
    cout << "All prerequisites (prerequisites first):\n";
    for (const string& id : order) {
        cout << id << ", " << courses.byNumber.at(id).courseTitle << '\n';
    }
}

int main() {
    Catalog courses;
    string choice;
    cout << "Welcome to the course planner.\n";
    while (true) {
        cout << "\n1. Load Data Structure.\n"
             << "2. Print Course List.\n"
             << "3. Print Course.\n"
             << "9. Exit\n\n"
             << "What would you like to do? ";
        // Reading text avoids stream failure on nonnumeric menu input.
        if (!getline(cin, choice)) {
            break;
        }
        choice = Trim(choice);
        if (choice == "9") {
            break;
        }
        if (choice == "1") {
            string filename;
            cout << "Enter the course data filename: ";
            if (!getline(cin, filename)) {
                break;
            }
            LoadCourses(Trim(filename), courses);
        } else if (choice == "2" || choice == "3") {
            if (courses.byNumber.empty()) {
                cout << "Please load course data first.\n";
            } else if (choice == "2") {
                PrintCourseList(courses);
            } else {
                string number;
                cout << "What course do you want to know about? ";
                if (!getline(cin, number)) {
                    break;
                }
                PrintCourse(courses, number);
            }
        } else {
            cout << (choice.empty() ? "Blank input" : choice)
                 << " is not a valid option.\n";
        }
    }
    cout << "Thank you for using the course planner!\n";
    return 0;
}
